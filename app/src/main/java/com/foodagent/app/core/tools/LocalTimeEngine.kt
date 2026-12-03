package com.foodagent.app.core.tools

import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * Pure on-device Kotlin port of `G:\mcp\gd-mcp\src\gd_mcp\time_engine.py`.
 *
 * Computes objective clock timestamps (`Asia/Shanghai` by default), chains cumulative timeline
 * offsets (commute, hotel rest, queue wait), parses Chinese/standard opening hours (including
 * cross-midnight `17:00-02:00`, `24小时营业`, multi-segment `11:00-14:00, 17:00-21:00`, and
 * `营业至20:30`), and evaluates arrival cutoff risk with a 30-minute last-order buffer.
 */
class LocalTimeEngine(
    private val defaultTimeZoneId: String = "Asia/Shanghai",
    private val nowProvider: (ZoneId) -> ZonedDateTime = { ZonedDateTime.now(it) }
) {
    data class OffsetStep(
        val label: String,
        val addMinutes: Int
    )

    fun evaluateFromArgs(args: JSONObject, tzOverride: String? = null): JSONObject {
        val tzName = tzOverride?.takeIf { it.isNotBlank() } ?: defaultTimeZoneId
        val referenceTime = optClean(args, "reference_time").ifBlank { null }
        val businessHours = optClean(args, "business_hours").ifBlank { null }
        val arrivalTime = optClean(args, "arrival_time").ifBlank { null }
        val dineMinutes = args.optInt("dine_minutes", 45).coerceIn(0, 360)
        val lastOrderBuffer = args.optInt("last_order_buffer_minutes", 30).coerceIn(0, 180)

        val offsets = mutableListOf<OffsetStep>()
        val rawOffsets = args.optJSONArray("offsets_minutes")
        if (rawOffsets != null) {
            for (i in 0 until minOf(rawOffsets.length(), 20)) {
                val item = rawOffsets.optJSONObject(i) ?: continue
                val label = optClean(item, "label").ifBlank { "step_${i + 1}" }
                val delta = item.optInt("add_minutes", 0).coerceIn(-1440, 4320)
                offsets.add(OffsetStep(label = label, addMinutes = delta))
            }
        }

        return evaluateTimeCheck(
            tzName = tzName,
            referenceTime = referenceTime,
            offsetsMinutes = offsets,
            businessHours = businessHours,
            arrivalTime = arrivalTime,
            dineMinutes = dineMinutes,
            lastOrderBufferMinutes = lastOrderBuffer
        )
    }

    fun evaluateTimeCheck(
        tzName: String = defaultTimeZoneId,
        referenceTime: String? = null,
        offsetsMinutes: List<OffsetStep> = emptyList(),
        businessHours: String? = null,
        arrivalTime: String? = null,
        dineMinutes: Int = 45,
        lastOrderBufferMinutes: Int = 30,
        nowOverride: ZonedDateTime? = null
    ): JSONObject {
        val zone = resolveZone(tzName)
        val now = nowOverride?.withZoneSameInstant(zone) ?: nowProvider(zone)
        val anchor = parseFlexibleDateTime(referenceTime, now = now)

        val milestonesArr = JSONArray()
        val timelineArr = JSONArray()
        val warningsArr = JSONArray()

        var cursor = anchor
        var totalAdded = 0
        offsetsMinutes.forEachIndexed { idx, step ->
            val label = step.label.trim().ifBlank { "step_${idx + 1}" }
            val delta = step.addMinutes
            totalAdded += delta
            cursor = cursor.plusMinutes(delta.toLong())
            val hm = cursor.format(HM_FMT)
            val wd = weekdayZh(cursor)
            milestonesArr.put(
                JSONObject().apply {
                    put("label", label)
                    put("add_minutes", delta)
                    put("cumulative_minutes", totalAdded)
                    put("timestamp", cursor.format(ISO_MIN_FMT))
                    put("clock_hm", hm)
                    put("weekday_zh", wd)
                }
            )
            timelineArr.put(
                JSONObject().apply {
                    put("time", hm)
                    put("title", label)
                    put("detail", "耗时 ${delta} 分钟（累计 ${totalAdded} 分钟）")
                    put("risk_level", "info")
                }
            )
        }

        val effectiveArrival = if (!arrivalTime.isNullOrBlank()) {
            parseFlexibleDateTime(arrivalTime, now = anchor)
        } else {
            cursor
        }

        var windowEvalJson: JSONObject? = null
        if (!businessHours.isNullOrBlank()) {
            val (intervals, is24h) = parseBusinessIntervals(businessHours, anchorDate = effectiveArrival)
            windowEvalJson = when {
                is24h -> {
                    val finishClock = effectiveArrival.plusMinutes(dineMinutes.coerceAtLeast(0).toLong()).format(HM_FMT)
                    timelineArr.put(
                        JSONObject().apply {
                            put("time", effectiveArrival.format(HM_FMT))
                            put("title", "营业时间核验（24小时）")
                            put("detail", "全天营业，时间充裕，预计用餐至 $finishClock")
                            put("risk_level", "ok")
                        }
                    )
                    JSONObject().apply {
                        put("business_hours_raw", businessHours)
                        put("parsed", true)
                        put("is_24h", true)
                        put("arrival_clock", effectiveArrival.format(YMD_HM_FMT))
                        put("window_status", "open_comfortable")
                        put("is_open_at_arrival", true)
                        put("minutes_until_close", 1440)
                        put("minutes_until_last_order", 1440)
                        put("estimated_finish_clock", finishClock)
                    }
                }
                intervals.isEmpty() -> {
                    warningsArr.put("营业时间「$businessHours」无法自动解析，请人工核对。")
                    JSONObject().apply {
                        put("business_hours_raw", businessHours)
                        put("parsed", false)
                        put("arrival_clock", effectiveArrival.format(YMD_HM_FMT))
                        put("window_status", "unparsed_hours")
                        put("is_open_at_arrival", JSONObject.NULL)
                    }
                }
                else -> {
                    val activeInterval = intervals.firstOrNull { (s, e) ->
                        !effectiveArrival.isBefore(s) && effectiveArrival.isBefore(e)
                    }
                    if (activeInterval != null) {
                        val (sDt, eDt) = activeInterval
                        val minsToClose = (Duration.between(effectiveArrival, eDt).seconds / 60.0).roundToInt()
                        val lastOrderDt = eDt.minusMinutes(lastOrderBufferMinutes.coerceAtLeast(0).toLong())
                        val minsToLastOrder = (Duration.between(effectiveArrival, lastOrderDt).seconds / 60.0).roundToInt()
                        val finishDt = effectiveArrival.plusMinutes(dineMinutes.coerceAtLeast(0).toLong())
                        val exceedsClosing = finishDt.isAfter(eDt)
                        val wStatus = if (minsToLastOrder < 0 || minsToClose < maxOf(15, dineMinutes / 2)) {
                            "tight_cutoff_risk"
                        } else {
                            "open_comfortable"
                        }
                        if (wStatus == "tight_cutoff_risk") {
                            warningsArr.put(
                                "到达时刻 ${effectiveArrival.format(HM_FMT)} 临近打烊（距打烊 ${minsToClose} 分钟，距最后点单 ${minsToLastOrder} 分钟），有截单风险。"
                            )
                        } else if (exceedsClosing) {
                            warningsArr.put(
                                "预计用餐至 ${finishDt.format(HM_FMT)} 略超打烊时间 ${eDt.format(HM_FMT)}，建议提早到店。"
                            )
                        }
                        timelineArr.put(
                            JSONObject().apply {
                                put("time", effectiveArrival.format(HM_FMT))
                                put("title", if (wStatus == "tight_cutoff_risk") "临近截单/打烊风险" else "营业中，时间充裕")
                                put(
                                    "detail",
                                    "营业时段 ${sDt.format(HM_FMT)}-${eDt.format(HM_FMT)}，距打烊 ${minsToClose} 分钟，距最后点单 ${minsToLastOrder} 分钟"
                                )
                                put("risk_level", if (wStatus == "tight_cutoff_risk") "warn" else "ok")
                            }
                        )
                        JSONObject().apply {
                            put("business_hours_raw", businessHours)
                            put("parsed", true)
                            put("is_24h", false)
                            put("arrival_clock", effectiveArrival.format(YMD_HM_FMT))
                            put("active_window", "${sDt.format(HM_FMT)}-${eDt.format(HM_FMT)}")
                            put("window_status", wStatus)
                            put("is_open_at_arrival", true)
                            put("minutes_until_close", minsToClose)
                            put("minutes_until_last_order", minsToLastOrder)
                            put("estimated_finish_clock", finishDt.format(HM_FMT))
                            put("exceeds_closing_if_dining", exceedsClosing)
                        }
                    } else {
                        val future = intervals.filter { it.first.isAfter(effectiveArrival) }
                        val past = intervals.filter { !it.second.isAfter(effectiveArrival) }
                        val nextOpen = future.firstOrNull()
                        val prevClose = past.lastOrNull()
                        val minsSinceClosed = prevClose?.let {
                            (Duration.between(it.second, effectiveArrival).seconds / 60.0).roundToInt()
                        }
                        val minsUntilNextOpen = nextOpen?.let {
                            (Duration.between(effectiveArrival, it.first).seconds / 60.0).roundToInt()
                        }
                        val wStatus = if (
                            minsUntilNextOpen != null &&
                            minsUntilNextOpen <= 180 &&
                            (minsSinceClosed == null || minsSinceClosed > 180)
                        ) {
                            "before_opening"
                        } else {
                            "closed_on_arrival"
                        }
                        val warnMsg = if (wStatus == "before_opening") {
                            "到达时刻 ${effectiveArrival.format(HM_FMT)} 尚未开门，距下一营业时段（${nextOpen?.first?.format(HM_FMT)}）还有 $minsUntilNextOpen 分钟。"
                        } else {
                            "到达时刻 ${effectiveArrival.format(HM_FMT)} 已打烊/午休（已关闭 ${minsSinceClosed ?: 0} 分钟），存在吃闭门羹风险。"
                        }
                        warningsArr.put(warnMsg)
                        timelineArr.put(
                            JSONObject().apply {
                                put("time", effectiveArrival.format(HM_FMT))
                                put("title", if (wStatus == "before_opening") "到达时尚未开门" else "到达时已打烊")
                                put("detail", warnMsg)
                                put("risk_level", if (wStatus == "before_opening") "warn" else "danger")
                            }
                        )
                        JSONObject().apply {
                            put("business_hours_raw", businessHours)
                            put("parsed", true)
                            put("is_24h", false)
                            put("arrival_clock", effectiveArrival.format(YMD_HM_FMT))
                            put("window_status", wStatus)
                            put("is_open_at_arrival", false)
                            if (minsSinceClosed != null) put("minutes_since_last_close", minsSinceClosed)
                            if (prevClose != null) {
                                put("last_closed_window", "${prevClose.first.format(HM_FMT)}-${prevClose.second.format(HM_FMT)}")
                            }
                            if (minsUntilNextOpen != null) put("minutes_until_next_open", minsUntilNextOpen)
                            if (nextOpen != null) {
                                put("next_open_window", "${nextOpen.first.format(HM_FMT)}-${nextOpen.second.format(HM_FMT)}")
                            }
                        }
                    }
                }
            }
        }

        return JSONObject().apply {
            put("status", "ok")
            put("timezone", tzName)
            put("current_now_iso", now.format(ISO_SEC_FMT))
            put("current_date", now.format(YMD_FMT))
            put("current_clock_hm", now.format(HM_FMT))
            put("current_weekday_zh", weekdayZh(now))
            put("anchor_iso", anchor.format(ISO_MIN_FMT))
            put("anchor_clock_hm", anchor.format(HM_FMT))
            put("final_timestamp", effectiveArrival.format(ISO_MIN_FMT))
            put("final_clock_hm", effectiveArrival.format(HM_FMT))
            put("milestones", milestonesArr)
            if (windowEvalJson != null) {
                put("business_window_evaluation", windowEvalJson)
            }
            put("timeline", timelineArr)
            put("warnings", warningsArr)
        }
    }

    fun parseBusinessIntervals(
        businessHours: String?,
        anchorDate: ZonedDateTime
    ): Pair<List<Pair<ZonedDateTime, ZonedDateTime>>, Boolean> {
        val text = businessHours?.trim().orEmpty()
        if (text.isEmpty()) return emptyList<Pair<ZonedDateTime, ZonedDateTime>>() to false

        val dayBase = anchorDate.withHour(0).withMinute(0).withSecond(0).withNano(0)
        if ("24小时" in text || "全天营业" in text || "00:00-24:00" in text) {
            return listOf(dayBase.minusDays(1) to dayBase.plusDays(2)) to true
        }

        val intervals = mutableListOf<Pair<ZonedDateTime, ZonedDateTime>>()
        for (match in TIME_RANGE_REGEX.findAll(text)) {
            val sh = match.groupValues[1].toInt()
            val sm = match.groupValues[2].toInt()
            val eh = match.groupValues[3].toInt()
            val em = match.groupValues[4].toInt()
            for (dayShift in listOf(-1L, 0L, 1L)) {
                val base = dayBase.plusDays(dayShift)
                val startDt = base.withHour(sh.coerceAtMost(23)).withMinute(sm.coerceAtMost(59))
                val endDt = if (eh == 24 && em == 0) {
                    base.plusDays(1)
                } else {
                    val candidate = base.withHour(eh.coerceAtMost(23)).withMinute(em.coerceAtMost(59))
                    if (eh < sh || (eh == sh && em <= sm)) {
                        candidate.plusDays(1)
                    } else {
                        candidate
                    }
                }
                intervals.add(startDt to endDt)
            }
        }

        if (intervals.isEmpty()) {
            val mUntil = UNTIL_REGEX.find(text)
            if (mUntil != null) {
                val eh = mUntil.groupValues[1].toInt()
                val em = mUntil.groupValues[2].toInt()
                val startDt = dayBase.withHour(9).withMinute(0)
                var endDt = if (eh == 24 && em == 0) {
                    dayBase.plusDays(1)
                } else {
                    dayBase.withHour(eh.coerceAtMost(23)).withMinute(em.coerceAtMost(59))
                }
                if (!endDt.isAfter(startDt)) {
                    endDt = endDt.plusDays(1)
                }
                intervals.add(startDt to endDt)
            }
        }

        intervals.sortBy { it.first }
        return intervals to false
    }

    fun parseFlexibleDateTime(raw: String?, now: ZonedDateTime): ZonedDateTime {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return now
        val mHhmm = HHMM_ONLY_REGEX.matchEntire(text)
        if (mHhmm != null) {
            var hour = mHhmm.groupValues[1].toInt()
            val minute = mHhmm.groupValues[2].toInt().coerceIn(0, 59)
            var dayOffset = 0L
            if (hour == 24 && minute == 0) {
                hour = 0
                dayOffset = 1L
            }
            return now
                .withHour(hour % 24)
                .withMinute(minute)
                .withSecond(0)
                .withNano(0)
                .plusDays(dayOffset)
        }
        val normalized = text.replace(' ', 'T')
        runCatching {
            return OffsetDateTime.parse(normalized).atZoneSameInstant(now.zone)
        }
        runCatching {
            return ZonedDateTime.parse(normalized).withZoneSameInstant(now.zone)
        }
        runCatching {
            return LocalDateTime.parse(normalized).atZone(now.zone)
        }
        throw IllegalArgumentException("无法解析时间格式：$raw（请使用 HH:MM 或 ISO-8601）")
    }

    private fun resolveZone(tzName: String): ZoneId {
        return runCatching { ZoneId.of(tzName) }.getOrElse {
            if (tzName in setOf("Asia/Shanghai", "Asia/Chongqing", "PRC", "CST")) {
                ZoneOffset.ofHours(8)
            } else {
                ZoneOffset.UTC
            }
        }
    }

    private fun weekdayZh(dt: ZonedDateTime): String = WEEKDAY_ZH[(dt.dayOfWeek.value - 1).coerceIn(0, 6)]

    private fun optClean(obj: JSONObject, key: String): String {
        if (!obj.has(key) || obj.isNull(key)) return ""
        val raw = obj.opt(key)?.toString()?.trim().orEmpty()
        return if (raw == "null" || raw == "undefined") "" else raw
    }

    companion object {
        private val WEEKDAY_ZH = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
        private val TIME_RANGE_REGEX = Regex("""(\d{1,2})\s*[:：]\s*(\d{2})\s*[-~～—至到]\s*(\d{1,2})\s*[:：]\s*(\d{2})""")
        private val UNTIL_REGEX = Regex("""(?:营业至|至|到)\s*(\d{1,2})\s*[:：]\s*(\d{2})""")
        private val HHMM_ONLY_REGEX = Regex("""^(\d{1,2})\s*[:：]\s*(\d{2})$""")

        private val HM_FMT = DateTimeFormatter.ofPattern("HH:mm")
        private val YMD_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        private val YMD_HM_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        private val ISO_MIN_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mmXXX")
        private val ISO_SEC_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")
    }
}
