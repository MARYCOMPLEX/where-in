package com.foodagent.app.edge

import com.foodagent.app.core.edge.EdgePayloadSanitizer
import com.foodagent.app.core.storage.InMemorySecretBackingStore
import com.foodagent.app.core.storage.SecretKeyStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure on-device payload sanitizer & secret zero-leak security gate tests.
 * Legacy cloud-gateway CallLedgerStore / OnDeviceToolRouter / EC P-256 tests were retired
 * alongside cloud gateway removal.
 */
class EdgeMcpM1Test {

    @Test
    fun payloadSanitizer_catchesAllNestedCredentialsAndApiKeys() {
        val forbiddenSamples = listOf(
            "web_session" to JSONObject().put("nested", JSONObject().put("web_session", "secret_val")),
            "dper" to JSONObject().put("items", JSONArray().put(JSONObject().put("dper", "dp_secret"))),
            "cookie" to JSONObject().put("Cookie", "a=1; b=2"),
            "authorization" to JSONObject().put("headers", JSONObject().put("Authorization", "Bearer sk-123")),
            "amap_key" to JSONObject().put("amap_key", "amap_123456"),
            "llm_api_key" to JSONObject().put("llm_api_key", "sk-deepseek-123"),
            "api_key" to JSONObject().put("meta", JSONObject().put("api_key", "secret")),
            "cticket" to JSONObject().put("cticket", "ctrip_cookie"),
            "localstorage" to JSONObject().put("localStorage", "{}")
        )

        forbiddenSamples.forEach { (expectedKey, payload) ->
            assertEquals(expectedKey, EdgePayloadSanitizer.findForbiddenKey(payload))
        }

        val cleanPayload = JSONObject().apply {
            put("shop_name", "古月楼早茶")
            put("public_rating", 4.7)
            put("avg_price", "¥52")
            put("opening_hours", "06:30-13:30")
            put("dishes", JSONArray().put("蟹黄汤包").put("烫干丝"))
        }
        assertNull(EdgePayloadSanitizer.findForbiddenKey(cleanPayload))
    }

    @Test
    fun combinedSanitizerAndSecretRedactor_guaranteesZeroSecretLeakageInDiagnostics() {
        val keyStore = SecretKeyStore(InMemorySecretBackingStore()).apply {
            setLlmApiKey("sk-deepseek-prod-99887766")
            setAmapApiKey("amap-web-key-55443322")
        }

        val leakyDiagnostic = "Error calling https://restapi.amap.com/v3/place/text?key=amap-web-key-55443322 " +
            "with Authorization: Bearer sk-deepseek-prod-99887766 and web_session=xhs_live_sess_01"

        val scrubbed = keyStore.redact(leakyDiagnostic)
        assertFalse(scrubbed.contains("sk-deepseek-prod-99887766"))
        assertFalse(scrubbed.contains("amap-web-key-55443322"))
        assertFalse(scrubbed.contains("xhs_live_sess_01"))
        assertTrue(scrubbed.contains("[REDACTED_LLM_KEY]"))
        assertTrue(scrubbed.contains("[REDACTED_AMAP_KEY]"))
    }
}
