package com.foodagent.app.agent

import com.foodagent.app.core.agent.LlmErrorCategory
import com.foodagent.app.core.agent.LlmException
import com.foodagent.app.core.agent.LlmStreamRequest
import com.foodagent.app.core.agent.OpenAiCompatibleLlmClient
import com.foodagent.app.core.storage.InMemorySecretBackingStore
import com.foodagent.app.core.storage.SecretKeyStore
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class OpenAiCompatibleLlmClientTest {

    @Test
    fun `resolveCompletionsUrl normalizes DeepSeek and avoids double v1`() {
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            OpenAiCompatibleLlmClient.resolveCompletionsUrl("https://api.deepseek.com")
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            OpenAiCompatibleLlmClient.resolveCompletionsUrl("https://api.deepseek.com/")
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            OpenAiCompatibleLlmClient.resolveCompletionsUrl("https://api.deepseek.com/v1")
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            OpenAiCompatibleLlmClient.resolveCompletionsUrl("https://api.deepseek.com/v1/")
        )
        assertEquals(
            "https://api.deepseek.com/chat/completions",
            OpenAiCompatibleLlmClient.resolveCompletionsUrl("https://api.deepseek.com/chat/completions")
        )
        assertEquals(
            "https://proxy.example.com/openai/v1/chat/completions",
            OpenAiCompatibleLlmClient.resolveCompletionsUrl("https://proxy.example.com/openai/v1")
        )

        try {
            OpenAiCompatibleLlmClient.resolveCompletionsUrl("http://api.deepseek.com", allowInsecureLocalhost = false)
            fail("Expected plaintext HTTP to be rejected")
        } catch (e: LlmException) {
            assertEquals(LlmErrorCategory.INVALID_CONFIG, e.category)
        }
    }

    @Test
    fun `streamChat reassembles fragmented tool_calls reasoning_content and DeepSeek cache usage`() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val sseBody = buildString {
                append("data: {\"id\":\"cmpl_1\",\"choices\":[{\"index\":0,\"delta\":{\"reasoning_content\":\"先查小红书和点评\"},\"finish_reason\":null}]}\n\n")
                append("data: {\"id\":\"cmpl_1\",\"choices\":[{\"index\":0,\"delta\":{\"reasoning_content\":\"交叉核验早茶\"},\"finish_reason\":null}]}\n\n")
                append("data: {\"id\":\"cmpl_1\",\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_x\",\"type\":\"function\",\"function\":{\"name\":\"xhs_notes_\",\"arguments\":\"{\\\"key\"}}]},\"finish_reason\":null}]}\n\n")
                append("data: {\"id\":\"cmpl_1\",\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"hs1\",\"function\":{\"name\":\"search\",\"arguments\":\"word\\\":\\\"泰州早茶\\\"}\"}}]},\"finish_reason\":null}]}\n\n")
                append("data: {\"id\":\"cmpl_1\",\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":1,\"id\":\"call_dp1\",\"type\":\"function\",\"function\":{\"name\":\"dianping_shop_search\",\"arguments\":\"{\\\"keyword\\\":\\\"富春茶社\\\"}\"}}]},\"finish_reason\":null}]}\n\n")
                append("data: {\"id\":\"cmpl_1\",\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"tool_calls\"}],\"usage\":{\"prompt_tokens\":1250,\"completion_tokens\":88,\"total_tokens\":1338,\"prompt_cache_hit_tokens\":640}}\n\n")
                append("data: [DONE]\n\n")
            }
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "text/event-stream; charset=utf-8")
                    .setBody(sseBody)
            )

            val secretKey = "sk-deepseek-test-secret-998877"
            val store = SecretKeyStore(InMemorySecretBackingStore(), allowLocalhostHttpForTests = true).apply {
                setLlmApiKey(secretKey)
            }
            val client = OpenAiCompatibleLlmClient(
                secretKeyStore = store,
                allowInsecureLocalhostForTest = true
            )

            val baseUrl = server.url("").toString().trimEnd('/')
            val reasoningDeltas = mutableListOf<String>()
            val resp = client.streamChat(
                request = LlmStreamRequest(
                    baseUrl = baseUrl,
                    model = "deepseek-reasoner",
                    messages = JSONArray().put(JSONObject().put("role", "user").put("content", "泰州早茶")),
                    tools = JSONArray().put(JSONObject().put("type", "function").put("function", JSONObject().put("name", "xhs_notes_search")))
                ),
                onReasoningDelta = { reasoningDeltas.add(it) }
            )

            val recorded = server.takeRequest()
            assertEquals("/v1/chat/completions", recorded.path)
            assertEquals("Bearer $secretKey", recorded.getHeader("Authorization"))

            assertEquals("先查小红书和点评交叉核验早茶", resp.reasoningContent)
            assertEquals(2, reasoningDeltas.size)
            assertEquals("tool_calls", resp.finishReason)
            assertEquals(2, resp.toolCalls.size)

            assertEquals("call_xhs1", resp.toolCalls[0].id)
            assertEquals("xhs_notes_search", resp.toolCalls[0].name)
            assertEquals("{\"keyword\":\"泰州早茶\"}", resp.toolCalls[0].argumentsJson)

            assertEquals("call_dp1", resp.toolCalls[1].id)
            assertEquals("dianping_shop_search", resp.toolCalls[1].name)
            assertEquals("{\"keyword\":\"富春茶社\"}", resp.toolCalls[1].argumentsJson)

            assertEquals(1250, resp.usage.promptTokens)
            assertEquals(88, resp.usage.completionTokens)
            assertEquals(640, resp.usage.cachedPromptTokens)
            assertEquals(1338, resp.usage.totalTokens)
            assertFalse(resp.usage.estimated)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `429 rate limit retries twice with backoff and succeeds on third attempt`() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(429).setBody("{\"error\":{\"message\":\"rate limited\"}}"))
            server.enqueue(MockResponse().setResponseCode(503).setBody("{\"error\":{\"message\":\"upstream busy\"}}"))
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .setBody(
                        "data: {\"choices\":[{\"delta\":{\"content\":\"推荐富春茶社\"}}]}\n\n" +
                            "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":100,\"completion_tokens\":20,\"total_tokens\":120}}\n\n" +
                            "data: [DONE]\n\n"
                    )
            )

            val client = OpenAiCompatibleLlmClient(
                keyLookupForUrl = { _, _ -> "sk-retry-test-key" },
                allowInsecureLocalhostForTest = true,
                retryDelaysMs = longArrayOf(10L, 15L)
            )
            val chunks = mutableListOf<String>()
            val resp = client.streamChat(
                request = LlmStreamRequest(
                    baseUrl = server.url("").toString().trimEnd('/'),
                    model = "deepseek-chat",
                    messages = JSONArray().put(JSONObject().put("role", "user").put("content", "hi"))
                ),
                onContentDelta = { chunks.add(it) }
            )

            assertEquals(3, server.requestCount)
            assertEquals("推荐富春茶社", resp.content)
            assertEquals(listOf("推荐富春茶社"), chunks)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `401 and 402 fail immediately without retry and redact secret key`() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val secret = "sk-never-leak-this-secret-12345"
            val store = SecretKeyStore(InMemorySecretBackingStore(), allowLocalhostHttpForTests = true).apply {
                setLlmApiKey(secret)
            }
            val client = OpenAiCompatibleLlmClient(
                keyLookupForUrl = { req, cfg -> store.getLlmApiKeyForUrl(req, cfg) },
                secretRedactor = { store.redact(it) },
                allowInsecureLocalhostForTest = true,
                retryDelaysMs = longArrayOf(5L, 5L)
            )
            val baseUrl = server.url("").toString().trimEnd('/')

            // 401 auth invalid
            server.enqueue(MockResponse().setResponseCode(401).setBody("{\"error\":{\"message\":\"Invalid key $secret\"}}"))
            try {
                client.streamChat(LlmStreamRequest(baseUrl, "deepseek-chat", JSONArray()))
                fail("Expected 401 LlmException")
            } catch (e: LlmException) {
                assertEquals(LlmErrorCategory.AUTH_INVALID, e.category)
                assertFalse("Key must never appear in exception", e.message.orEmpty().contains(secret))
            }
            assertEquals(1, server.requestCount)

            // 402 insufficient balance
            server.enqueue(MockResponse().setResponseCode(402).setBody("{\"error\":{\"message\":\"Insufficient Balance\"}}"))
            try {
                client.streamChat(LlmStreamRequest(baseUrl, "deepseek-chat", JSONArray()))
                fail("Expected 402 LlmException")
            } catch (e: LlmException) {
                assertEquals(LlmErrorCategory.INSUFFICIENT_BALANCE, e.category)
            }
            assertEquals(2, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `authorization header is stripped on cross-origin redirect`() = runBlocking {
        val primary = MockWebServer()
        val foreign = MockWebServer()
        primary.start()
        foreign.start()
        try {
            foreign.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "application/json")
                    .setBody("{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}")
            )
            primary.enqueue(
                MockResponse()
                    .setResponseCode(307)
                    .addHeader("Location", foreign.url("/v1/chat/completions").toString())
            )

            val secret = "sk-origin-bound-secret-777"
            val store = SecretKeyStore(InMemorySecretBackingStore(), allowLocalhostHttpForTests = true).apply {
                setLlmApiKey(secret)
            }
            val client = OpenAiCompatibleLlmClient(
                secretKeyStore = store,
                allowInsecureLocalhostForTest = true
            )

            client.streamChat(
                LlmStreamRequest(
                    baseUrl = primary.url("").toString().trimEnd('/'),
                    model = "deepseek-chat",
                    messages = JSONArray().put(JSONObject().put("role", "user").put("content", "test"))
                )
            )

            val reqPrimary = primary.takeRequest()
            val reqForeign = foreign.takeRequest()
            assertEquals("Bearer $secret", reqPrimary.getHeader("Authorization"))
            assertNull("Foreign redirect host must NEVER receive Authorization header", reqForeign.getHeader("Authorization"))
        } finally {
            primary.shutdown()
            foreign.shutdown()
        }
    }

    @Test
    fun `testConfiguration verifies tool_calls support and warns when unsupported`() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val client = OpenAiCompatibleLlmClient(
                keyLookupForUrl = { _, _ -> "sk-probe-test-key" },
                allowInsecureLocalhostForTest = true
            )
            val baseUrl = server.url("").toString().trimEnd('/')

            // Supported: returns tool_calls
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        {
                          "choices": [{
                            "message": {
                              "role": "assistant",
                              "content": null,
                              "tool_calls": [{
                                "id": "call_ping",
                                "type": "function",
                                "function": {"name": "ping_probe", "arguments": "{\"text\":\"ok\"}"}
                              }]
                            }
                          }]
                        }
                        """.trimIndent()
                    )
            )
            val passRes = client.testConfiguration(baseUrl, "deepseek-chat", 0.3)
            assertTrue(passRes.ok)
            assertTrue(passRes.supportsToolCalling)
            assertNull(passRes.errorCategory)

            // Unsupported: returns plain text without tool_calls
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "application/json")
                    .setBody("""{"choices":[{"message":{"role":"assistant","content":"ok"}}]}""")
            )
            val failRes = client.testConfiguration(baseUrl, "plain-text-model", 0.3)
            assertFalse(failRes.ok)
            assertFalse(failRes.supportsToolCalling)
            assertEquals(LlmErrorCategory.TOOL_CALLING_UNSUPPORTED, failRes.errorCategory)
            assertNotNull(failRes.message)
        } finally {
            server.shutdown()
        }
    }
}
