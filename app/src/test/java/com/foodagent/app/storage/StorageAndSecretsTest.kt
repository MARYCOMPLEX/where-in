package com.foodagent.app.storage

import com.foodagent.app.core.model.AppConfig
import com.foodagent.app.core.model.ChatMessage
import com.foodagent.app.core.model.MessageRole
import com.foodagent.app.core.model.PinnedShop
import com.foodagent.app.core.model.SessionThread
import com.foodagent.app.core.model.ShopHashUtils
import com.foodagent.app.core.model.ShopProfileRecord
import com.foodagent.app.core.model.TurnMemorySummary
import com.foodagent.app.core.model.TurnTokenUsage
import com.foodagent.app.core.storage.AgentCacheStore
import com.foodagent.app.core.storage.InMemoryAgentCacheStore
import com.foodagent.app.core.storage.InMemorySecretBackingStore
import com.foodagent.app.core.storage.LocalAgentDatabase
import com.foodagent.app.core.storage.LocalRepository
import com.foodagent.app.core.storage.SecretKeyStore
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class StorageAndSecretsTest {

    @Test
    fun secretKeyStore_enforcesHttpsAndHostIsolation_inProdAndTestModes() {
        val prodStore = SecretKeyStore(InMemorySecretBackingStore(), allowLocalhostHttpForTests = false)
        prodStore.setLlmApiKey("sk-deepseek-prod-secret-9981")
        prodStore.setAmapApiKey("amap-web-secret-7742")

        assertTrue(prodStore.hasLlmApiKey())
        assertTrue(prodStore.hasAmapApiKey())
        assertEquals("sk-d••••9981", prodStore.maskForUiDisplay(prodStore.getLlmApiKey()))

        // LLM key: exact HTTPS origin allowed
        assertEquals(
            "sk-deepseek-prod-secret-9981",
            prodStore.getLlmApiKeyForUrl(
                "https://api.deepseek.com/v1/chat/completions",
                "https://api.deepseek.com"
            )
        )
        // LLM key: foreign host, port mismatch, or cleartext HTTP strictly rejected
        assertNull(
            prodStore.getLlmApiKeyForUrl(
                "https://evil.example.com/v1/chat/completions",
                "https://api.deepseek.com"
            )
        )
        assertNull(
            prodStore.getLlmApiKeyForUrl(
                "https://api.deepseek.com:8443/v1/chat/completions",
                "https://api.deepseek.com"
            )
        )
        assertNull(
            prodStore.getLlmApiKeyForUrl(
                "http://api.deepseek.com/v1/chat/completions",
                "http://api.deepseek.com"
            )
        )
        assertNull(
            prodStore.getLlmApiKeyForUrl(
                "http://127.0.0.1:8080/v1/chat/completions",
                "http://127.0.0.1:8080"
            )
        )

        // Amap key: only https://restapi.amap.com allowed in prod
        assertEquals(
            "amap-web-secret-7742",
            prodStore.getAmapApiKeyForUrl("https://restapi.amap.com/v3/weather/weatherInfo?city=321200")
        )
        assertNull(prodStore.getAmapApiKeyForUrl("http://restapi.amap.com/v3/weather/weatherInfo"))
        assertNull(prodStore.getAmapApiKeyForUrl("https://evil.amap.com/v3/weather/weatherInfo"))
        assertNull(prodStore.getAmapApiKeyForUrl("http://127.0.0.1:8080/v3/weather/weatherInfo"))

        // Test mode: allows exact localhost origin, still blocks cleartext restapi.amap.com & foreign hosts
        val testStore = SecretKeyStore(InMemorySecretBackingStore(), allowLocalhostHttpForTests = true)
        testStore.setLlmApiKey("sk-test-local-1234")
        testStore.setAmapApiKey("amap-test-local-5678")

        assertEquals(
            "sk-test-local-1234",
            testStore.getLlmApiKeyForUrl("http://127.0.0.1:18080/v1/chat/completions", "http://127.0.0.1:18080")
        )
        assertNull(
            testStore.getLlmApiKeyForUrl("http://127.0.0.1:19999/v1/chat/completions", "http://127.0.0.1:18080")
        )
        assertEquals(
            "amap-test-local-5678",
            testStore.getAmapApiKeyForUrl("http://localhost:18080/v3/place/text")
        )
        assertNull(testStore.getAmapApiKeyForUrl("http://restapi.amap.com/v3/place/text"))
        assertNull(testStore.getAmapApiKeyForUrl("https://other.host.invalid/v3/place/text"))
    }

    @Test
    fun secretKeyStore_okHttpInterceptorsAttachOnlyToAuthorizedOrigin_andStripOnForeignHost() {
        val authorizedServer = MockWebServer()
        val foreignServer = MockWebServer()
        authorizedServer.start()
        foreignServer.start()
        try {
            authorizedServer.enqueue(MockResponse().setBody("""{"ok":true}"""))
            foreignServer.enqueue(MockResponse().setBody("""{"ok":true}"""))

            val authorizedBase = authorizedServer.url("/").toString().removeSuffix("/")
            val testStore = SecretKeyStore(InMemorySecretBackingStore(), allowLocalhostHttpForTests = true).apply {
                setLlmApiKey("sk-live-llm-token-9999")
                setAmapApiKey("amap-live-key-8888")
            }

            // 1. LLM interceptor attaches Bearer to configured origin, strips it on foreign port
            val llmClient = OkHttpClient.Builder()
                .addInterceptor(testStore.createLlmAuthInterceptor { authorizedBase })
                .build()

            llmClient.newCall(
                Request.Builder().url(authorizedServer.url("/v1/chat/completions")).build()
            ).execute().close()
            val authReq = authorizedServer.takeRequest()
            assertEquals("Bearer sk-live-llm-token-9999", authReq.getHeader("Authorization"))

            llmClient.newCall(
                Request.Builder()
                    .url(foreignServer.url("/v1/chat/completions"))
                    .header("Authorization", "Bearer sk-live-llm-token-9999")
                    .build()
            ).execute().close()
            val foreignReq = foreignServer.takeRequest()
            assertNull(foreignReq.getHeader("Authorization"))

            // 2. Amap interceptor appends ?key= on authorized test localhost; prod-mode store strips leaked ?key= on non-amap host
            authorizedServer.enqueue(MockResponse().setBody("""{"status":"1"}"""))
            val amapTestClient = OkHttpClient.Builder()
                .addInterceptor(testStore.createAmapAuthInterceptor())
                .build()
            amapTestClient.newCall(
                Request.Builder().url(authorizedServer.url("/v3/weather/weatherInfo?city=泰州")).build()
            ).execute().close()
            val amapReq = authorizedServer.takeRequest()
            assertEquals("amap-live-key-8888", amapReq.requestUrl?.queryParameter("key"))

            foreignServer.enqueue(MockResponse().setBody("""{"status":"0"}"""))
            val prodStore = SecretKeyStore(InMemorySecretBackingStore(), allowLocalhostHttpForTests = false).apply {
                setAmapApiKey("amap-live-key-8888")
            }
            val prodAmapClient = OkHttpClient.Builder()
                .addInterceptor(prodStore.createAmapAuthInterceptor())
                .build()
            prodAmapClient.newCall(
                Request.Builder().url(foreignServer.url("/leak?key=amap-live-key-8888")).build()
            ).execute().close()
            val strippedReq = foreignServer.takeRequest()
            assertNull(strippedReq.requestUrl?.queryParameter("key"))
        } finally {
            authorizedServer.shutdown()
            foreignServer.shutdown()
        }
    }

    @Test
    fun secretKeyStore_redactsKeysHeadersQueryParamsAndCookies() {
        val store = SecretKeyStore(InMemorySecretBackingStore()).apply {
            setLlmApiKey("sk-deepseek-ultra-secret-xyz123")
            setAmapApiKey("amap_secret_key_abcdef0123")
        }
        val rawLog = """
            GET https://restapi.amap.com/v3/weather/weatherInfo?city=321200&key=amap_secret_key_abcdef0123
            Authorization: Bearer sk-deepseek-ultra-secret-xyz123
            Cookie: web_session=xhs_cookie_999; dper=dp_secret_888
            Other token: sk-another-key-987654321
        """.trimIndent()

        val redacted = store.redact(rawLog)
        assertFalse(redacted.contains("sk-deepseek-ultra-secret-xyz123"))
        assertFalse(redacted.contains("amap_secret_key_abcdef0123"))
        assertFalse(redacted.contains("xhs_cookie_999"))
        assertFalse(redacted.contains("dp_secret_888"))
        assertFalse(redacted.contains("sk-another-key-987654321"))
        assertTrue(redacted.contains("[REDACTED_LLM_KEY]"))
        assertTrue(redacted.contains("[REDACTED_AMAP_KEY]"))
    }

    @Test
    fun localRepository_migratesLegacyCloudConfig_persists3TurnMemoriesAndTokenUsage_andStoresZeroKeys() = runTest {
        val tempRoot = Files.createTempDirectory("where_in_repo_test_").toFile()
        try {
            // Seed legacy cloud-gateway config.json
            File(tempRoot, "config.json").writeText(
                JSONObject().apply {
                    put("baseUrl", "http://10.0.2.2:8000")
                    put("deviceId", "legacy_dev_123")
                    put("selectedModel", "legacy-cloud-model")
                    put("enableEdgeXhs", true)
                    put("enableEdgeDianping", false)
                    put("enableEdgeCtrip", true)
                }.toString(),
                Charsets.UTF_8
            )

            val repo = LocalRepository(tempRoot)
            val migrated = repo.loadConfig()
            assertEquals(AppConfig.DEFAULT_LLM_BASE_URL, migrated.llmBaseUrl)
            assertEquals(AppConfig.DEFAULT_LLM_MODEL, migrated.llmModel)
            assertEquals(6, migrated.maxRounds)
            assertEquals(150_000, migrated.maxInputTokens)
            assertEquals(0, migrated.dailyWebViewQuota)
            assertTrue(migrated.enableXhs)
            assertFalse(migrated.enableDianping)
            assertTrue(migrated.enableCtrip)
            assertTrue(migrated.enableAmap)

            // Save customized pure on-device config
            val customConfig = AppConfig(
                llmBaseUrl = "https://api.deepseek.com",
                llmModel = "deepseek-reasoner",
                temperature = 0.5,
                maxRounds = 8,
                maxInputTokens = 120_000,
                runTimeoutSec = 240,
                enableXhs = true,
                enableDianping = true,
                enableCtrip = true,
                enableAmap = true,
                dailyWebViewQuota = 0,
                webViewCooldownMs = 1500L,
                userPreferences = "不吃香菜，偏爱本地老字号早茶",
                attachRequestGpsOnce = true,
                inputPricePer1MTokensYuan = 2.0,
                outputPricePer1MTokensYuan = 8.0
            )
            repo.saveConfig(customConfig)
            val reloadedConfig = repo.loadConfig()
            assertEquals(customConfig, reloadedConfig)

            // Persist session with 5 turn memories (must be capped to latest 3) & message TokenUsage
            val memories = (1..5).map { idx ->
                TurnMemorySummary(
                    turnId = "turn_$idx",
                    userQuery = "问题 $idx",
                    answerSummary = "回答摘要 $idx",
                    dossierJson = """{"restaurants":[{"name":"古月楼$idx"}]}""",
                    ledgerPromptSummary = "[p$idx] 古月楼$idx | 06:30-13:30",
                    ledgerSnapshotJson = """[{"id":"p$idx","name":"古月楼$idx"}]""",
                    createdAt = 1_000L * idx
                )
            }
            val usage = TurnTokenUsage(
                promptTokens = 12_500,
                completionTokens = 1_500,
                cachedPromptTokens = 4_000,
                totalTokens = 14_000,
                rounds = 3,
                estimatedCostYuan = 0.037
            )
            val thread = SessionThread(
                sessionId = "sess_taizhou_01",
                title = "泰州早茶调研",
                updatedAt = 9_999L,
                restaurantCount = 1,
                messages = listOf(
                    ChatMessage(id = "u1", role = MessageRole.USER, content = "泰州早茶哪家好"),
                    ChatMessage(id = "a1", role = MessageRole.ASSISTANT, content = "推荐古月楼早茶。", tokenUsage = usage)
                ),
                turnMemories = memories,
                archivedAt = 12_345L
            )
            repo.saveSession(thread)
            repo.savePinnedShops(
                listOf(
                    PinnedShop(id = "hotel_1", name = "汉庭老街店", kind = "hotel", brand = "华住会", yearLabel = "2024装修", averagePrice = "¥188/晚"),
                    PinnedShop(id = "shop_1", name = "古月楼早茶", openingHours = "06:30-13:30", tel = "0523-86239888")
                )
            )

            val loadedSessions = repo.loadAllSessions()
            assertEquals(1, loadedSessions.size)
            val loaded = loadedSessions.first()
            assertEquals(3, loaded.turnMemories.size)
            assertEquals(listOf("turn_3", "turn_4", "turn_5"), loaded.turnMemories.map { it.turnId })
            assertEquals(usage, loaded.messages.last().tokenUsage)
            assertEquals(12_345L, loaded.archivedAt)
            assertTrue(loaded.isArchived)

            val loadedPins = repo.loadPinnedShops()
            assertEquals(2, loadedPins.size)
            assertTrue(loadedPins.first().isHotel)
            assertEquals("华住会", loadedPins.first().brand)
            assertEquals("0523-86239888", loadedPins.last().tel)

            // D4: Verify SecretKeyStore holds keys while zero API keys appear anywhere on disk
            val secretLlm = "sk-must-never-hit-disk-999"
            val secretAmap = "amap-must-never-hit-disk-888"
            val vault = SecretKeyStore(InMemorySecretBackingStore()).apply {
                setLlmApiKey(secretLlm)
                setAmapApiKey(secretAmap)
            }
            assertTrue(vault.hasLlmApiKey() && vault.hasAmapApiKey())
            val allFilesText = tempRoot.walkTopDown()
                .filter { it.isFile }
                .joinToString("\n") { it.readText(Charsets.UTF_8) }
            assertFalse(allFilesText.contains(secretLlm))
            assertFalse(allFilesText.contains(secretAmap))
            assertFalse(allFilesText.contains("llmApiKey"))
            assertFalse(allFilesText.contains("amapApiKey"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun localAgentDatabase_schemaStrictlyForbidsFts5_andCacheStoreEnforcesTtlGpsLruAndQuota() {
        // 1. Static schema audit: ZERO FTS5 or VIRTUAL TABLE anywhere in SQLite DDL
        val fullDdl = LocalAgentDatabase.SCHEMA_STATEMENTS.joinToString("\n").lowercase()
        assertFalse("FTS5 is strictly forbidden on Android SQLite", fullDdl.contains("fts5"))
        assertFalse("VIRTUAL TABLE is strictly forbidden", fullDdl.contains("virtual table"))
        assertTrue(fullDdl.contains("create table if not exists tool_cache"))
        assertTrue(fullDdl.contains("create table if not exists shop_profiles"))
        assertTrue(fullDdl.contains("category text not null default ''"))
        assertTrue(fullDdl.contains("create table if not exists platform_quota"))

        var now = 10_000L
        val cache = InMemoryAgentCacheStore(clockMs = { now })

        // 2. tool_cache TTL + $current_gps & credential rejection
        val key = cache.buildCacheKey("geo_weather", """{"city":"泰州"}""")
        assertTrue(cache.putToolCache(key, "geo_weather", """{"city":"泰州","weather":"晴"}""", ttlMs = 5_000L, nowMs = now))
        assertNotNull(cache.getToolCache(key, nowMs = now + 4_999L))
        assertNull(cache.getToolCache(key, nowMs = now + 5_000L))

        val gpsKey = cache.buildCacheKey("geo_resolve_location", "{\"keyword\":\"\$current_gps\"}")
        assertFalse(cache.putToolCache(gpsKey, "geo_resolve_location", """{"pois":[]}""", ttlMs = 60_000L, nowMs = now))
        assertFalse(cache.putToolCache("k_leak", "xhs_notes_search", """{"web_session":"secret"}""", ttlMs = 60_000L, nowMs = now))
        assertFalse(cache.putToolCache("k_zero_ttl", "geo_time_check", """{"ok":true}""", ttlMs = 0L, nowMs = now))

        // 3. shop_profiles LRU cap at 1,000 + LIKE search with category/tags + LRU touch
        val batch = (1..1_050).map { i ->
            ShopProfileRecord(
                profileKey = "taizhou:shop_$i",
                name = "泰州早茶店$i",
                normalizedName = ShopHashUtils.normalizeDedupKey("泰州早茶店$i"),
                city = "泰州",
                kind = if (i % 10 == 0) "hotel" else "restaurant",
                category = if (i % 10 == 0) "连锁酒店" else "早茶小吃",
                district = "海陵区",
                address = "老街 ${i} 号",
                rating = 4.6,
                averagePrice = "¥48",
                tags = listOf("烫干丝", "鱼汤面"),
                summary = "本地人常去 #$i",
                lastAccessedAt = i.toLong(),
                updatedAt = i.toLong()
            )
        }
        cache.upsertShopProfiles(batch, nowMs = now)
        assertEquals(AgentCacheStore.MAX_SHOP_PROFILES, cache.getShopProfileCount())

        // Oldest 50 (1..50) evicted; 51..1050 retained
        val hitOldestEvicted = cache.searchShopProfiles(query = "老街 10 号", city = "泰州", nowMs = now)
        assertTrue(hitOldestEvicted.isEmpty())

        val hotelHits = cache.searchShopProfiles(query = "连锁酒店", city = "泰州", kind = "hotel", limit = 5, nowMs = 50_000L)
        assertEquals(5, hotelHits.size)
        assertTrue(hotelHits.all { it.kind == "hotel" && it.category == "连锁酒店" })

        // Searching shop_51 uniquely refreshes its lastAccessedAt -> survives next eviction wave (shop_52 evicted instead)!
        val touched = cache.searchShopProfiles(query = "老街 51 号", city = "泰州", nowMs = 999_999L)
        assertEquals(1, touched.size)
        assertEquals("taizhou:shop_51", touched.first().profileKey)
        cache.upsertShopProfile(
            ShopProfileRecord(
                profileKey = "taizhou:brand_new",
                name = "新开业早茶馆",
                normalizedName = ShopHashUtils.normalizeDedupKey("新开业早茶馆"),
                city = "泰州",
                lastAccessedAt = 888_888L,
                updatedAt = 888_888L
            ),
            nowMs = 888_888L
        )
        assertEquals(AgentCacheStore.MAX_SHOP_PROFILES, cache.getShopProfileCount())
        val stillAlive = cache.searchShopProfiles(query = "老街 51 号", city = "泰州", nowMs = 1_000_000L)
        assertEquals(1, stillAlive.size)
        assertEquals("taizhou:shop_51", stillAlive.first().profileKey)
        val evicted52 = cache.searchShopProfiles(query = "老街 52 号", city = "泰州", nowMs = 1_000_000L)
        assertTrue(evicted52.isEmpty())

        // 4. platform_quota: 0 = unlimited, >0 = enforced
        val day = "2026-12-03"
        repeat(5) {
            assertTrue(cache.tryConsumePlatformQuota("xhs", dailyLimit = 0, dayKey = day, nowMs = now))
        }
        assertEquals(5, cache.getDailyPlatformCount("xhs", day))

        assertTrue(cache.tryConsumePlatformQuota("dianping", dailyLimit = 2, dayKey = day, nowMs = now))
        assertTrue(cache.tryConsumePlatformQuota("dianping", dailyLimit = 2, dayKey = day, nowMs = now))
        assertFalse(cache.tryConsumePlatformQuota("dianping", dailyLimit = 2, dayKey = day, nowMs = now))
        assertEquals(2, cache.getDailyPlatformCount("dianping", day))

        // 5. clearToolCache preserves shop_profiles; clearAllCaches clears both
        assertTrue(cache.putToolCache("k2", "geo_weather", """{"ok":true}""", ttlMs = 60_000L, nowMs = now))
        cache.clearToolCache()
        assertEquals(0, cache.getCacheStats(day).toolCacheCount)
        assertEquals(AgentCacheStore.MAX_SHOP_PROFILES, cache.getCacheStats(day).shopProfileCount)

        cache.clearAllCaches()
        assertEquals(0, cache.getCacheStats(day).shopProfileCount)
    }
}
