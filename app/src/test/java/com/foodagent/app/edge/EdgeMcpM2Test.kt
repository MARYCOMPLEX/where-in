package com.foodagent.app.edge

import com.foodagent.app.core.edge.EdgeExecutionCallbacks
import com.foodagent.app.core.edge.IsolatedWebViewEngine
import com.foodagent.app.core.edge.OnDeviceDianpingRunner
import com.foodagent.app.core.edge.OnDeviceXhsRunner
import com.foodagent.app.core.edge.PlatformGentleRateLimiter
import com.foodagent.app.core.edge.WebMessageGuardDecision
import com.foodagent.app.core.edge.WebMessageOriginGuard
import com.foodagent.app.core.edge.WebViewExtractionDriver
import com.foodagent.app.core.edge.WebViewExtractionResult
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure on-device WebView origin guard and XHS / Dianping runner contract tests.
 * Verifies main-frame isolation, challenge-domain bridge suspension, public-field whitelist,
 * PARSER_EMPTY vs explicit_empty semantics, background suspension timeout, and zero credential leaks.
 */
class EdgeMcpM2Test {

    @Test
    fun sameOriginSubframeBusinessMessage_isStrictlyRejected_whileMainFrameAccepted() {
        val xhsGuard = WebMessageOriginGuard.forPlatform("xhs")
        val validMsg = JSONObject().put("type", "extraction_result").put("notes", JSONArray()).toString()

        // 1. Same-origin child <iframe> MUST be rejected
        val subframeDecision = xhsGuard.evaluateMessage(
            sourceOrigin = "https://www.xiaohongshu.com",
            isMainFrame = false,
            rawMessage = validMsg
        )
        assertTrue(subframeDecision is WebMessageGuardDecision.Rejected)
        assertEquals("SUBFRAME_MESSAGE_REJECTED", (subframeDecision as WebMessageGuardDecision.Rejected).reason)
        assertEquals(1, xhsGuard.rejectedSubframeCount)
        assertEquals(0, xhsGuard.acceptedMainFrameCount)

        // 2. Cross-origin verification/login domain on main frame MUST be rejected
        val crossOriginDecision = xhsGuard.evaluateMessage(
            sourceOrigin = "https://verify.meituan.com",
            isMainFrame = true,
            rawMessage = validMsg
        )
        assertTrue(crossOriginDecision is WebMessageGuardDecision.Rejected)
        assertEquals(1, xhsGuard.rejectedOriginCount)

        // 3. Exact allowlisted business origin on top-level main frame is ACCEPTED
        val mainFrameDecision = xhsGuard.evaluateMessage(
            sourceOrigin = "https://www.xiaohongshu.com",
            isMainFrame = true,
            rawMessage = validMsg
        )
        assertTrue(mainFrameDecision is WebMessageGuardDecision.Accepted)
        assertEquals(1, xhsGuard.acceptedMainFrameCount)

        // 4. Payload containing `web_session` / `dper` / `api_key` is REJECTED even on main frame
        val leakyMsg = JSONObject().put("type", "extraction_result").put("web_session", "secret_xhs_cookie").toString()
        val leakDecision = xhsGuard.evaluateMessage(
            sourceOrigin = "https://www.xiaohongshu.com",
            isMainFrame = true,
            rawMessage = leakyMsg
        )
        assertTrue(leakDecision is WebMessageGuardDecision.Rejected)
        assertEquals(1, xhsGuard.rejectedCredentialLeakCount)
    }

    @Test
    fun bridgeDomainIsolation_suspendsOnChallengeDomainAndReattachesOnBusinessReturn() {
        val dpGuard = WebMessageOriginGuard.forPlatform("dianping")
        assertTrue(dpGuard.shouldSuspendBridgeForUrl("https://verify.meituan.com/v2/web/general_page"))
        assertTrue(dpGuard.shouldSuspendBridgeForUrl("https://passport.meituan.com/account/unitivelogin"))
        assertTrue(dpGuard.shouldSuspendBridgeForUrl("https://mlogin.dianping.com/mlogin/smslogin?redir=test"))
        assertTrue(WebMessageOriginGuard.isChallengeUrl("dianping", "https://verify.meituan.com/v2/web/general_page"))
        assertTrue(WebMessageOriginGuard.isChallengeUrl("dianping", "https://mlogin.dianping.com/mlogin/smslogin?redir=test"))
        assertTrue(WebMessageOriginGuard.isChallengeUrl("xhs", "https://www.xiaohongshu.com/website-login/captcha"))

        assertFalse(dpGuard.shouldSuspendBridgeForUrl("https://m.dianping.com/shop/123456"))
        assertFalse(dpGuard.shouldSuspendBridgeForUrl("https://www.dianping.com/shop/123456"))
        assertFalse(WebMessageOriginGuard.isChallengeUrl("dianping", "https://m.dianping.com/shop/123456"))
    }

    @Test
    fun dianpingRunner_supportsDotAndUnderscoreCapabilities_whitelistsPublicFields_andTracksPausedWait() = runTest {
        val lifecycleEvents = mutableListOf<String>()
        val fakeDriver = object : WebViewExtractionDriver {
            override suspend fun extract(
                callId: String,
                platform: String,
                targetUrl: String,
                extractScriptJs: String,
                onAwaitingUser: suspend (String) -> Unit,
                onResumedRunning: suspend () -> Unit
            ): WebViewExtractionResult {
                assertTrue(extractScriptJs.contains(callId))
                onAwaitingUser("大众点评滑块验证")
                onResumedRunning()
                return WebViewExtractionResult.Success(
                    payload = JSONObject().apply {
                        put("shop_id", "dp_9981")
                        put("name", "古月楼早茶")
                        put("address", "泰州市海陵区老街 18 号")
                        put("opening_hours", "06:30-13:30")
                        put("public_rating", 4.7)
                        put("avg_price", "¥52")
                        // Private / non-whitelisted fields MUST be stripped by runner
                        put("personal_coupon", "满100减30会员券")
                        put("member_discount", "VIP88折")
                    },
                    pausedWaitMs = 4_200L
                )
            }
        }

        val dpRunner = OnDeviceDianpingRunner(
            driver = fakeDriver,
            rateLimiter = PlatformGentleRateLimiter(minCooldownMs = 0L, maxCooldownMs = 0L),
            enableInternalCache = false
        )
        assertTrue("dianping.shop.detail" in dpRunner.supportedCapabilities)
        assertTrue("dianping_shop_detail" in dpRunner.supportedCapabilities)

        val out = dpRunner.execute(
            capabilityId = "dianping_shop_detail",
            args = JSONObject().put("shop_id", "dp_9981").put("city", "泰州"),
            callbacks = EdgeExecutionCallbacks(
                callId = "dp_call_01",
                onAwaitingUser = { lifecycleEvents.add("AWAITING:$it") },
                onResumedRunning = { lifecycleEvents.add("RESUMED") }
            )
        )

        assertEquals("ok_with_data", out.resultStatus)
        assertEquals(4_200L, out.pausedWaitMs)
        assertEquals(listOf("AWAITING:大众点评滑块验证", "RESUMED"), lifecycleEvents)
        assertEquals("古月楼早茶", out.payload.optString("name"))
        assertEquals(4.7, out.payload.optDouble("public_rating"), 0.01)
        assertEquals(4.7, out.payload.optDouble("rating"), 0.01)
        assertFalse(out.payload.has("personal_coupon"))
        assertFalse(out.payload.has("member_discount"))
    }

    @Test
    fun blankDomReturnsUnavailableParserEmptyWithoutCaching_whileExplicitEmptyReturnsOkEmpty() = runTest {
        var calls = 0
        val blankDomDriver = object : WebViewExtractionDriver {
            override suspend fun extract(
                callId: String,
                platform: String,
                targetUrl: String,
                extractScriptJs: String,
                onAwaitingUser: suspend (String) -> Unit,
                onResumedRunning: suspend () -> Unit
            ): WebViewExtractionResult {
                calls += 1
                return WebViewExtractionResult.Success(
                    JSONObject().put("notes", JSONArray()).put("explicit_empty", false)
                )
            }
        }
        val xhsRunner = OnDeviceXhsRunner(
            driver = blankDomDriver,
            rateLimiter = PlatformGentleRateLimiter(minCooldownMs = 0L, maxCooldownMs = 0L),
            enableInternalCache = true
        )
        val args = JSONObject().put("keyword", "泰州早茶").put("city", "泰州")
        val out1 = xhsRunner.execute("xhs_notes_search", "1.0", args)
        assertEquals("unavailable", out1.resultStatus)
        assertEquals("PARSER_EMPTY", out1.errorCode)

        // MUST NOT cache PARSER_EMPTY -> second call re-executes driver
        val out2 = xhsRunner.execute("xhs_notes_search", "1.0", args)
        assertEquals("unavailable", out2.resultStatus)
        assertEquals(2, calls)

        // Explicit empty marker -> honest ok_empty
        var emptyCalls = 0
        val explicitEmptyDriver = object : WebViewExtractionDriver {
            override suspend fun extract(
                callId: String,
                platform: String,
                targetUrl: String,
                extractScriptJs: String,
                onAwaitingUser: suspend (String) -> Unit,
                onResumedRunning: suspend () -> Unit
            ): WebViewExtractionResult {
                emptyCalls += 1
                return WebViewExtractionResult.Success(
                    JSONObject().put("shops", JSONArray()).put("explicit_empty", true)
                )
            }
        }
        val dpRunner = OnDeviceDianpingRunner(
            driver = explicitEmptyDriver,
            rateLimiter = PlatformGentleRateLimiter(minCooldownMs = 0L, maxCooldownMs = 0L),
            enableInternalCache = true
        )
        val dpArgs = JSONObject().put("keyword", "不存在的店铺xyz").put("city", "泰州")
        val dpOut1 = dpRunner.execute("dianping_shop_search", "1.0", dpArgs)
        assertEquals("ok_empty", dpOut1.resultStatus)
        val dpOut2 = dpRunner.execute("dianping_shop_search", "1.0", dpArgs)
        assertEquals("ok_empty", dpOut2.resultStatus)
        assertTrue(dpOut2.payload.optBoolean("edge_l0_cache_hit", false))
        assertEquals(1, emptyCalls)
    }

    @Test
    fun runnersHandleCancelBackgroundTimeoutAndBlockCredentialLeaks() = runTest {
        val cancelDriver = object : WebViewExtractionDriver {
            override suspend fun extract(
                callId: String,
                platform: String,
                targetUrl: String,
                extractScriptJs: String,
                onAwaitingUser: suspend (String) -> Unit,
                onResumedRunning: suspend () -> Unit
            ): WebViewExtractionResult {
                onAwaitingUser("小红书登录验证")
                return WebViewExtractionResult.CancelledByUser("USER_CANCELLED", pausedWaitMs = 1_500L)
            }
        }
        val xhsCancel = OnDeviceXhsRunner(
            driver = cancelDriver,
            rateLimiter = PlatformGentleRateLimiter(minCooldownMs = 0L, maxCooldownMs = 0L)
        )
        val cancelOut = xhsCancel.execute("xhs_notes_search", args = JSONObject().put("keyword", "泰州早茶"))
        assertEquals("cancelled", cancelOut.resultStatus)
        assertEquals("USER_CANCELLED", cancelOut.errorCode)
        assertEquals(1_500L, cancelOut.pausedWaitMs)

        val bgTimeoutDriver = object : WebViewExtractionDriver {
            override suspend fun extract(
                callId: String,
                platform: String,
                targetUrl: String,
                extractScriptJs: String,
                onAwaitingUser: suspend (String) -> Unit,
                onResumedRunning: suspend () -> Unit
            ): WebViewExtractionResult = WebViewExtractionResult.BackgroundTimeout(
                reason = "BACKGROUND_WAIT_TIMEOUT",
                pausedWaitMs = 75_000L
            )
        }
        val dpTimeout = OnDeviceDianpingRunner(
            driver = bgTimeoutDriver,
            rateLimiter = PlatformGentleRateLimiter(minCooldownMs = 0L, maxCooldownMs = 0L)
        )
        val bgOut = dpTimeout.execute("dianping_shop_search", args = JSONObject().put("keyword", "古月楼"))
        assertEquals("timeout", bgOut.resultStatus)
        assertEquals("BACKGROUND_WAIT_TIMEOUT", bgOut.errorCode)
        assertEquals(75_000L, bgOut.pausedWaitMs)

        val leakyDriver = object : WebViewExtractionDriver {
            override suspend fun extract(
                callId: String,
                platform: String,
                targetUrl: String,
                extractScriptJs: String,
                onAwaitingUser: suspend (String) -> Unit,
                onResumedRunning: suspend () -> Unit
            ): WebViewExtractionResult = WebViewExtractionResult.Success(
                JSONObject().put("notes", JSONArray()).put("dper", "secret_dianping_token")
            )
        }
        val leakyRunner = OnDeviceXhsRunner(
            driver = leakyDriver,
            rateLimiter = PlatformGentleRateLimiter(minCooldownMs = 0L, maxCooldownMs = 0L)
        )
        val leakOut = leakyRunner.execute("xhs_notes_search", args = JSONObject().put("keyword", "鱼汤面"))
        assertEquals("error", leakOut.resultStatus)
        assertEquals("BLOCKED_FORBIDDEN_CREDENTIAL_dper", leakOut.errorCode)
        assertFalse(leakOut.payload.toString().contains("secret_dianping_token"))
    }

    @Test
    fun extractionScripts_areSingleShotBackgroundSafeProbesWithoutInPageTimersOrCredentialAccess() {
        val scripts = listOf(
            OnDeviceXhsRunner.buildExtractScript("xhs_notes_search", "call_xhs_search"),
            OnDeviceXhsRunner.buildExtractScript("xhs_note_comments", "call_xhs_comments"),
            OnDeviceDianpingRunner.buildExtractScript("dianping_shop_search", "call_dp_search"),
            OnDeviceDianpingRunner.buildExtractScript("dianping_shop_detail", "call_dp_detail")
        )

        scripts.forEach { js ->
            assertFalse("In-page setTimeout must not exist (Kotlin coroutine drives polling)", js.contains("setTimeout"))
            assertFalse("In-page setInterval must not exist", js.contains("setInterval"))
            assertTrue("Must honor Kotlin final-probe flag", js.contains(IsolatedWebViewEngine.FINAL_PROBE_FLAG))
            assertTrue("Must emit honest parser_empty on final empty probe", js.contains("parser_empty"))
            assertFalse("Must never access document.cookie", js.contains("document.cookie"))
            assertFalse("Must never access localStorage", js.contains("localStorage"))
            assertFalse("Must never access sessionStorage", js.contains("sessionStorage"))
        }

        val wrappedFinal = IsolatedWebViewEngine.wrapProbeInvocation(scripts[0], isFinalProbe = true)
        assertTrue(wrappedFinal.startsWith("window.${IsolatedWebViewEngine.FINAL_PROBE_FLAG}=true;\n"))
        assertTrue(wrappedFinal.contains("call_xhs_search"))

        assertEquals(
            "https://www.xiaohongshu.com/search_result/?keyword=test",
            IsolatedWebViewEngine.upgradeHttpToHttps("http://www.xiaohongshu.com/search_result/?keyword=test")
        )
        assertEquals(
            "https://m.dianping.com/search/keyword/0/0_test",
            IsolatedWebViewEngine.upgradeHttpToHttps("https://m.dianping.com/search/keyword/0/0_test")
        )
        assertEquals(
            "https://www.xiaohongshu.com/explore/68600112233445566778899a",
            IsolatedWebViewEngine.redactUrlForLog(
                "https://www.xiaohongshu.com/explore/68600112233445566778899a?xsec_token=SECRET_TOK&xsec_source=pc_search"
            )
        )
        // Comment probe MUST guard against /404 share-QR pages before auth checks and NEVER match bare .qrcode-img
        val commentJs = OnDeviceXhsRunner.buildExtractScript("xhs_note_comments", "call_xhs_404_check")
        assertTrue(commentJs.contains("当前笔记暂时无法浏览"))
        assertTrue(commentJs.contains("note_unavailable"))
        assertFalse("Comment probe must not treat bare .qrcode-img as login challenge", commentJs.contains(".qrcode-img"))
    }

    @Test
    fun xhsNotesSearch_cachesInternalXsecToken_withoutLeakingToPayload_andAppendsToCommentsUrl() = runTest {
        val capturedUrls = mutableListOf<String>()
        val fakeDriver = object : WebViewExtractionDriver {
            override suspend fun extract(
                callId: String,
                platform: String,
                targetUrl: String,
                extractScriptJs: String,
                onAwaitingUser: suspend (String) -> Unit,
                onResumedRunning: suspend () -> Unit
            ): WebViewExtractionResult {
                capturedUrls.add(targetUrl)
                return if (targetUrl.contains("/search_result/")) {
                    WebViewExtractionResult.Success(
                        JSONObject().put(
                            "notes",
                            JSONArray().put(
                                JSONObject().apply {
                                    put("note_id", "68600112233445566778899a")
                                    put("title", "泰州早茶实测不踩雷")
                                    put("sanitized_text", "干丝和鱼汤面都很不错")
                                    put("author", "吃货小王")
                                    put("likes", 328)
                                    put("nav_xsec", "AB_test_xsec_token_123")
                                    put("nav_source", "pc_search")
                                }
                            )
                        ).put("explicit_empty", false)
                    )
                } else {
                    WebViewExtractionResult.Success(
                        JSONObject().apply {
                            put("note_title", "泰州早茶实测不踩雷")
                            put("note_desc", "本地人常去的老字号，建议 7 点半前到。")
                            put(
                                "comments",
                                JSONArray().put(
                                    JSONObject()
                                        .put("content", "古月楼蟹黄包确实鲜，但周末 8 点后要排队 40 分钟")
                                        .put("author", "泰州土著")
                                        .put("like_count", 42)
                                )
                            )
                            put("explicit_empty", false)
                        }
                    )
                }
            }
        }

        val runner = OnDeviceXhsRunner(
            driver = fakeDriver,
            rateLimiter = PlatformGentleRateLimiter(minCooldownMs = 0L, maxCooldownMs = 0L),
            enableInternalCache = false
        )

        val searchOut = runner.execute(
            "xhs_notes_search",
            args = JSONObject().put("keyword", "泰州早茶").put("city", "泰州")
        )
        assertEquals("ok_with_data", searchOut.resultStatus)
        val searchJson = searchOut.payload.toString()
        assertFalse("xsec_token must never leak into returned payload", searchJson.contains("AB_test_xsec_token_123"))
        assertFalse("nav_xsec must be stripped by sanitizer", searchJson.contains("nav_xsec"))
        assertTrue(runner.hasCachedTokenForAnyNote(searchOut.payload))

        val commentOut = runner.execute(
            "xhs_note_comments",
            args = JSONObject().put("note_id", "68600112233445566778899a")
        )
        assertEquals("ok_with_data", commentOut.resultStatus)
        assertEquals(2, capturedUrls.size)
        assertEquals(
            "https://www.xiaohongshu.com/explore/68600112233445566778899a?xsec_token=AB_test_xsec_token_123&xsec_source=pc_search",
            capturedUrls[1]
        )
        assertEquals(1, commentOut.payload.optJSONArray("comments")?.length())
        assertEquals("泰州早茶实测不踩雷", commentOut.payload.optString("note_title"))
        assertTrue(commentOut.payload.optString("note_desc").contains("本地人常去"))
    }

    @Test
    fun xhsNoteComments_unavailable404_evictsStaleToken_andReturnsHonestUnavailable() = runTest {
        val capturedUrls = mutableListOf<String>()
        var stage = 0
        val fakeDriver = object : WebViewExtractionDriver {
            override suspend fun extract(
                callId: String,
                platform: String,
                targetUrl: String,
                extractScriptJs: String,
                onAwaitingUser: suspend (String) -> Unit,
                onResumedRunning: suspend () -> Unit
            ): WebViewExtractionResult {
                capturedUrls.add(targetUrl)
                stage += 1
                return when (stage) {
                    1 -> WebViewExtractionResult.Success(
                        JSONObject().put(
                            "notes",
                            JSONArray().put(
                                JSONObject()
                                    .put("note_id", "68600112233445566778899b")
                                    .put("title", "某篇失效笔记")
                                    .put("nav_xsec", "EXPIRED_TOK_999")
                                    .put("nav_source", "pc_search")
                            )
                        )
                    )
                    else -> WebViewExtractionResult.Success(
                        JSONObject()
                            .put("comments", JSONArray())
                            .put("explicit_empty", false)
                            .put("note_unavailable", true)
                    )
                }
            }
        }

        val runner = OnDeviceXhsRunner(
            driver = fakeDriver,
            rateLimiter = PlatformGentleRateLimiter(minCooldownMs = 0L, maxCooldownMs = 0L)
        )
        val searchOut = runner.execute("xhs_notes_search", args = JSONObject().put("keyword", "测试"))
        assertTrue(runner.hasCachedTokenForAnyNote(searchOut.payload))

        val c1 = runner.execute("xhs_note_comments", args = JSONObject().put("note_id", "68600112233445566778899b"))
        assertEquals("unavailable", c1.resultStatus)
        assertEquals("XHS_NOTE_UNAVAILABLE", c1.errorCode)
        assertTrue(capturedUrls[1].contains("xsec_token=EXPIRED_TOK_999"))
        assertFalse("Stale token must be evicted after 404/unavailable", runner.hasCachedTokenForAnyNote(searchOut.payload))

        val c2 = runner.execute("xhs_note_comments", args = JSONObject().put("note_id", "68600112233445566778899b"))
        assertEquals("unavailable", c2.resultStatus)
        assertFalse("Evicted token must not be resent", capturedUrls[2].contains("EXPIRED_TOK_999"))
    }

    @Test
    fun dianpingRunner_usesPcDesktopUrlsWithCityIdMap_andSupportsShopListAndXhrCacheProbes() = runTest {
        assertEquals(99, OnDeviceDianpingRunner.resolveCityId(cityName = "泰州"))
        assertEquals(99, OnDeviceDianpingRunner.resolveCityId(cityName = "泰州市"))
        assertEquals(99, OnDeviceDianpingRunner.resolveCityId(keyword = "泰州 早茶"))
        assertEquals(6, OnDeviceDianpingRunner.resolveCityId(cityName = "苏州"))
        assertEquals(208, OnDeviceDianpingRunner.resolveCityId(cityName = "顺德"))
        assertEquals(1, OnDeviceDianpingRunner.resolveCityId(cityName = "未知小城"))

        val capturedUrls = mutableListOf<String>()
        val fakeDriver = object : WebViewExtractionDriver {
            override suspend fun extract(
                callId: String,
                platform: String,
                targetUrl: String,
                extractScriptJs: String,
                onAwaitingUser: suspend (String) -> Unit,
                onResumedRunning: suspend () -> Unit
            ): WebViewExtractionResult {
                capturedUrls.add(targetUrl)
                return if (targetUrl.contains("/search/keyword/")) {
                    WebViewExtractionResult.Success(
                        JSONObject().put(
                            "shops",
                            JSONArray().put(
                                JSONObject().apply {
                                    put("shop_id", "H889900")
                                    put("name", "瑞年豐·丰德园(迎春西路店)")
                                    put("category", "早茶")
                                    put("district", "海陵区")
                                    put("public_rating", 4.7)
                                    put("review_count", 1520)
                                    put("avg_price", "¥43")
                                }
                            )
                        )
                    )
                } else {
                    WebViewExtractionResult.Success(
                        JSONObject().apply {
                            put("shop_id", "H889900")
                            put("name", "瑞年豐·丰德园(迎春西路店)")
                            put("address", "迎春西路1号")
                            put("opening_hours", "营业中 06:00-12:00")
                            put("public_rating", 4.7)
                            put("review_count", 1520)
                            put("avg_price", "¥43")
                        }
                    )
                }
            }
        }

        val dpRunner = OnDeviceDianpingRunner(
            driver = fakeDriver,
            rateLimiter = PlatformGentleRateLimiter(minCooldownMs = 0L, maxCooldownMs = 0L)
        )

        val searchOut = dpRunner.execute(
            "dianping_shop_search",
            args = JSONObject().put("keyword", "泰州 早茶").put("city", "泰州")
        )
        assertEquals("ok_with_data", searchOut.resultStatus)
        assertEquals("https://www.dianping.com/search/keyword/99/10_%E6%97%A9%E8%8C%B6", capturedUrls[0])
        assertEquals(1520, searchOut.payload.optJSONArray("shops")?.optJSONObject(0)?.optInt("review_count"))

        val multiTokenOut = dpRunner.execute(
            "dianping_shop_search",
            args = JSONObject().put("keyword", "瑞年豐 丰德园 泰州").put("city", "泰州")
        )
        assertEquals("ok_with_data", multiTokenOut.resultStatus)
        assertTrue("Path must use %20 instead of +", capturedUrls[1].contains("%20"))
        assertFalse("Path must not contain literal +", capturedUrls[1].contains("+"))
        assertTrue(capturedUrls[1].startsWith("https://www.dianping.com/search/keyword/99/10_"))

        val detailOut = dpRunner.execute(
            "dianping_shop_detail",
            args = JSONObject().put("shop_id", "H889900").put("city", "泰州")
        )
        assertEquals("ok_with_data", detailOut.resultStatus)
        assertEquals("https://www.dianping.com/shop/H889900", capturedUrls[2])
        assertEquals(1520, detailOut.payload.optInt("review_count"))

        val searchJs = OnDeviceDianpingRunner.buildExtractScript("dianping_shop_search", "dp_s")
        val detailJs = OnDeviceDianpingRunner.buildExtractScript("dianping_shop_detail", "dp_d")
        assertTrue(searchJs.contains("#shop-all-list"))
        assertTrue(detailJs.contains("__xhrCache__"))
        assertTrue(detailJs.contains("unify/shop.bin"))
    }
}
