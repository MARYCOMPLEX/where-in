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
    }
}
