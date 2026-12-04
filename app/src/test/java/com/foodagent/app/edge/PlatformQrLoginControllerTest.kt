package com.foodagent.app.edge

import com.foodagent.app.core.edge.IsolatedWebViewEngine
import com.foodagent.app.core.edge.PlatformQrLoginController
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformQrLoginControllerTest {

    @Test
    fun desktopLoginUrlsAndPoolKeysForceDesktopChannelsForBothPlatforms() {
        assertEquals("https://www.xiaohongshu.com/login", PlatformQrLoginController.desktopLoginUrl("xhs"))
        assertEquals("https://www.xiaohongshu.com/login", PlatformQrLoginController.desktopLoginUrl("xhs_pc"))
        assertEquals("https://account.dianping.com/pclogin", PlatformQrLoginController.desktopLoginUrl("dianping"))

        assertEquals("xhs_qr", IsolatedWebViewEngine.desktopQrPoolKey("xhs"))
        assertEquals("dianping_qr", IsolatedWebViewEngine.desktopQrPoolKey("dianping"))
        assertTrue(IsolatedWebViewEngine.isDesktopPoolKey("xhs"))
        assertTrue(IsolatedWebViewEngine.isDesktopPoolKey("xhs_qr"))
        assertTrue(IsolatedWebViewEngine.isDesktopPoolKey("dianping_qr"))
        assertFalse(IsolatedWebViewEngine.isDesktopPoolKey("dianping"))

        assertTrue(IsolatedWebViewEngine.hasAuthCookieInHeader("xhs_qr", "a1=123; web_session=real_tok"))
        assertTrue(IsolatedWebViewEngine.hasAuthCookieInHeader("dianping_qr", "_lxsdk=abc; dper=real_dper"))
        assertFalse(IsolatedWebViewEngine.hasAuthCookieInHeader("dianping_qr", "_lxsdk=abc; _hc.v=xyz"))
    }

    @Test
    fun qrProbeScriptsAreStrictlyReadOnlyWithoutTimersOrCredentialAccess() {
        listOf("xhs", "dianping").forEach { platform ->
            val script = PlatformQrLoginController.buildQrProbeScript(platform)
            assertFalse("Must not contain setTimeout", script.contains("setTimeout"))
            assertFalse("Must not contain setInterval", script.contains("setInterval"))
            assertFalse("Must never access document.cookie", script.contains("document.cookie"))
            assertFalse("Must never access localStorage", script.contains("localStorage"))
            assertFalse("Must never access sessionStorage", script.contains("sessionStorage"))
            assertTrue("Must inspect qrcode-img selector", script.contains("qrcode-img"))
        }
    }

    @Test
    fun parseQrProbeJsonHandlesDoubleEncodedEvaluateJavascriptOutput() {
        val innerJson = JSONObject()
            .put("status", "qr_ready")
            .put("qrDataUrl", "data:image/png;base64,iVBORw0KGgo=")
            .put("qrImageUrl", "")
            .put("pageUrl", "https://account.dianping.com/pclogin")
            .put("loggedInDom", false)
            .toString()

        // Android WebView.evaluateJavascript wraps returned JS strings in extra JSON quotes
        val doubleEncoded = JSONObject.quote(innerJson)
        val snap = PlatformQrLoginController.parseQrProbeJson(doubleEncoded)

        assertEquals("qr_ready", snap.status)
        assertEquals("data:image/png;base64,iVBORw0KGgo=", snap.qrDataUrl)
        assertNull(snap.qrImageUrl)
        assertEquals("https://account.dianping.com/pclogin", snap.pageUrl)
        assertFalse(snap.loggedInDom)

        val verifyInner = JSONObject()
            .put("status", "verification_required")
            .put("challengeUrl", "https://verify.meituan.com/v2/app/general_page?requestCode=abc")
            .put("reason", "大众点评触发美团风控滑块验证")
            .put("loggedInDom", false)
            .toString()
        val verifySnap = PlatformQrLoginController.parseQrProbeJson(JSONObject.quote(verifyInner))
        assertEquals("verification_required", verifySnap.status)
        assertEquals("https://verify.meituan.com/v2/app/general_page?requestCode=abc", verifySnap.challengeUrl)
        assertEquals("大众点评触发美团风控滑块验证", verifySnap.reason)

        val nullSnap = PlatformQrLoginController.parseQrProbeJson("null", fallbackUrl = "https://www.xiaohongshu.com/login")
        assertEquals("loading", nullSnap.status)
        assertEquals("https://www.xiaohongshu.com/login", nullSnap.pageUrl)
    }

    @Test
    fun manualVerificationUrlDetectionAllowsNormalPcLoginPagesAndFlagsCaptcha() {
        // Normal PC QR login pages MUST NOT be flagged as manual captcha redirects
        assertFalse(PlatformQrLoginController.isManualVerificationUrl("xhs", "https://www.xiaohongshu.com/login?redirectPath=https%3A%2F%2Fwww.xiaohongshu.com%2Fexplore"))
        assertFalse(PlatformQrLoginController.isManualVerificationUrl("dianping", "https://account.dianping.com/pclogin"))

        // Real captcha / verification URLs MUST be flagged
        assertTrue(PlatformQrLoginController.isManualVerificationUrl("dianping", "https://verify.meituan.com/v2/app/general_page?requestCode=123&action=spiderindefence"))
        assertTrue(PlatformQrLoginController.isManualVerificationUrl("xhs", "https://www.xiaohongshu.com/website-login/captcha?verifyUuid=xyz"))
        assertTrue(PlatformQrLoginController.isManualVerificationUrl("xhs", "https://sec.xiaohongshu.com/verify"))
        assertTrue(PlatformQrLoginController.isManualVerificationUrl("xhs", "https://www.xiaohongshu.com/login?error_code=471"))

        assertTrue(PlatformQrLoginController.isLoginChallenge("小红书需要登录或完成滑块验证", "https://www.xiaohongshu.com/search_result"))
        assertFalse(PlatformQrLoginController.isLoginChallenge("大众点评触发滑块安全验证", "https://verify.meituan.com/v2/app/general_page"))
    }
}
