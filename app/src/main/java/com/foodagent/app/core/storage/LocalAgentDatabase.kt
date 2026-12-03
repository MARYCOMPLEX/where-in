package com.foodagent.app.core.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.foodagent.app.core.model.CacheStats
import com.foodagent.app.core.model.ShopProfileRecord
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.LocalDate

/**
 * Unified local cache, shop-profile archive (LRU capped at 1,000), and optional platform daily
 * quota interface. Implemented by both `LocalAgentDatabase` (Android SQLiteOpenHelper, NO FTS5)
 * and `InMemoryAgentCacheStore` (pure JVM unit tests).
 */
interface AgentCacheStore {
    fun buildCacheKey(toolName: String, canonicalParamsJson: String): String
    fun getToolCache(cacheKey: String, nowMs: Long = System.currentTimeMillis()): String?

    /**
     * Stores tool result JSON with TTL.
     * Security guard: rejects if `ttlMs <= 0`, if `cacheKey`/`payloadJson` references
     * `$current_gps`, or if payload JSON contains forbidden credential keys.
     */
    fun putToolCache(
        cacheKey: String,
        toolName: String,
        payloadJson: String,
        ttlMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean

    fun purgeExpiredCache(nowMs: Long = System.currentTimeMillis()): Int
    fun clearToolCache()

    fun upsertShopProfile(record: ShopProfileRecord, nowMs: Long = System.currentTimeMillis())
    fun upsertShopProfiles(records: List<ShopProfileRecord>, nowMs: Long = System.currentTimeMillis())

    fun searchShopProfiles(
        query: String = "",
        city: String = "",
        kind: String? = null,
        limit: Int = 12,
        nowMs: Long = System.currentTimeMillis()
    ): List<ShopProfileRecord>

    fun getShopProfileCount(): Int
    fun clearShopProfiles()

    fun getDailyPlatformCount(platform: String, dayKey: String = currentDayKey()): Int

    /**
     * Attempts to consume 1 platform WebView page-load slot.
     * - When `dailyLimit <= 0` (default unlimited): increments daily telemetry counter and returns `true`.
     * - When `dailyLimit > 0` and current count >= `dailyLimit`: returns `false` without incrementing.
     */
    fun tryConsumePlatformQuota(
        platform: String,
        dailyLimit: Int,
        dayKey: String = currentDayKey(),
        nowMs: Long = System.currentTimeMillis()
    ): Boolean

    fun getCacheStats(dayKey: String = currentDayKey()): CacheStats
    fun clearAllCaches()

    companion object {
        const val MAX_SHOP_PROFILES = 1000
        fun currentDayKey(): String = LocalDate.now().toString()
    }
}

internal object AgentCacheGuard {
    private val forbiddenJsonKeys = setOf(
        "cookie",
        "cookies",
        "set-cookie",
        "web_session",
        "dper",
        "authorization",
        "llm_api_key",
        "amap_key",
        "api_key",
        "apikey"
    )

    fun sha256Hex(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return buildString(64) {
            for (b in digest) {
                append(String.format("%02x", b))
            }
        }
    }

    fun isForbiddenToCache(cacheKey: String, payloadJson: String): Boolean {
        if (cacheKey.contains("\$current_gps", ignoreCase = true)) return true
        if (payloadJson.contains("\$current_gps", ignoreCase = true)) return true
        val parsed = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return false
        return containsForbiddenKey(parsed)
    }

    private fun containsForbiddenKey(obj: Any?): Boolean {
        return when (obj) {
            is JSONObject -> {
                val iter = obj.keys()
                while (iter.hasNext()) {
                    val key = iter.next()
                    if (key.trim().lowercase() in forbiddenJsonKeys) return true
                    if (containsForbiddenKey(obj.opt(key))) return true
                }
                false
            }
            is JSONArray -> {
                for (i in 0 until obj.length()) {
                    if (containsForbiddenKey(obj.opt(i))) return true
                }
                false
            }
            else -> false
        }
    }

    fun stringListToJson(items: List<String>): String {
        val arr = JSONArray()
        items.filter { it.isNotBlank() }.distinct().forEach { arr.put(it) }
        return arr.toString()
    }

    fun jsonToStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun escapeSqlLike(raw: String): String {
        return raw
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
    }
}

/**
 * Android SQLiteOpenHelper implementing `AgentCacheStore`.
 * Strictly standard SQLite tables + B-tree indexes + `LIKE` queries (ZERO FTS5).
 */
class LocalAgentDatabase(
    context: Context
) : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION), AgentCacheStore {

    private val appContext = context.applicationContext

    override fun onCreate(db: SQLiteDatabase) {
        SCHEMA_STATEMENTS.forEach { sql -> db.execSQL(sql) }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        SCHEMA_STATEMENTS.forEach { sql -> db.execSQL(sql) }
    }

    override fun buildCacheKey(toolName: String, canonicalParamsJson: String): String {
        if (canonicalParamsJson.contains("\$current_gps", ignoreCase = true)) {
            return "NO_CACHE_\$current_gps_${toolName.trim().lowercase()}"
        }
        return AgentCacheGuard.sha256Hex("${toolName.trim().lowercase()}|$canonicalParamsJson")
    }

    @Synchronized
    override fun getToolCache(cacheKey: String, nowMs: Long): String? {
        if (cacheKey.isBlank() || cacheKey.contains("\$current_gps", ignoreCase = true)) return null
        val db = readableDatabase
        db.rawQuery(
            "SELECT payload_json, expires_at FROM $TABLE_TOOL_CACHE WHERE cache_key = ? LIMIT 1",
            arrayOf(cacheKey)
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val payload = cursor.getString(0)
            val expiresAt = cursor.getLong(1)
            if (expiresAt <= nowMs) {
                runCatching {
                    writableDatabase.delete(TABLE_TOOL_CACHE, "cache_key = ?", arrayOf(cacheKey))
                }
                return null
            }
            return payload
        }
    }

    @Synchronized
    override fun putToolCache(
        cacheKey: String,
        toolName: String,
        payloadJson: String,
        ttlMs: Long,
        nowMs: Long
    ): Boolean {
        if (ttlMs <= 0L || cacheKey.isBlank() || toolName.isBlank()) return false
        if (AgentCacheGuard.isForbiddenToCache(cacheKey, payloadJson)) return false
        val db = writableDatabase
        val values = ContentValues().apply {
            put("cache_key", cacheKey)
            put("tool_name", toolName.trim().lowercase())
            put("payload_json", payloadJson)
            put("created_at", nowMs)
            put("expires_at", nowMs + ttlMs)
        }
        db.insertWithOnConflict(TABLE_TOOL_CACHE, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        return true
    }

    @Synchronized
    override fun purgeExpiredCache(nowMs: Long): Int {
        return writableDatabase.delete(
            TABLE_TOOL_CACHE,
            "expires_at <= ?",
            arrayOf(nowMs.toString())
        )
    }

    @Synchronized
    override fun clearToolCache() {
        writableDatabase.delete(TABLE_TOOL_CACHE, null, null)
    }

    @Synchronized
    override fun upsertShopProfile(record: ShopProfileRecord, nowMs: Long) {
        upsertShopProfiles(listOf(record), nowMs)
    }

    @Synchronized
    override fun upsertShopProfiles(records: List<ShopProfileRecord>, nowMs: Long) {
        if (records.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (record in records) {
                if (record.profileKey.isBlank() || record.name.isBlank()) continue
                val accessed = if (record.lastAccessedAt > 0L) record.lastAccessedAt else nowMs
                val updated = if (record.updatedAt > 0L) record.updatedAt else nowMs
                val values = ContentValues().apply {
                    put("profile_key", record.profileKey)
                    put("name", record.name)
                    put("normalized_name", record.normalizedName)
                    put("city", record.city)
                    put("kind", record.kind.ifBlank { "restaurant" })
                    put("category", record.category)
                    put("district", record.district)
                    put("address", record.address)
                    if (record.rating != null) put("rating", record.rating) else putNull("rating")
                    put("average_price", record.averagePrice)
                    put("opening_hours", record.openingHours)
                    put("tel", record.tel)
                    if (record.lat != null) put("lat", record.lat) else putNull("lat")
                    if (record.lng != null) put("lng", record.lng) else putNull("lng")
                    put("sources_json", AgentCacheGuard.stringListToJson(record.sources))
                    put("tags_json", AgentCacheGuard.stringListToJson(record.tags))
                    put("summary", record.summary)
                    put("last_accessed_at", accessed)
                    put("updated_at", updated)
                }
                db.insertWithOnConflict(TABLE_SHOP_PROFILES, null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }
            pruneShopProfilesToLruCap(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun pruneShopProfilesToLruCap(db: SQLiteDatabase) {
        db.execSQL(
            """
            DELETE FROM $TABLE_SHOP_PROFILES
            WHERE profile_key NOT IN (
                SELECT profile_key FROM $TABLE_SHOP_PROFILES
                ORDER BY last_accessed_at DESC, updated_at DESC
                LIMIT ${AgentCacheStore.MAX_SHOP_PROFILES}
            )
            """.trimIndent()
        )
    }

    @Synchronized
    override fun searchShopProfiles(
        query: String,
        city: String,
        kind: String?,
        limit: Int,
        nowMs: Long
    ): List<ShopProfileRecord> {
        val safeLimit = limit.coerceIn(1, 50)
        val whereClauses = mutableListOf<String>()
        val args = mutableListOf<String>()

        val cleanCity = city.trim()
        if (cleanCity.isNotEmpty()) {
            val escaped = "%${AgentCacheGuard.escapeSqlLike(cleanCity)}%"
            whereClauses.add("(city LIKE ? ESCAPE '\\' OR address LIKE ? ESCAPE '\\')")
            args.add(escaped)
            args.add(escaped)
        }

        val cleanKind = kind?.trim().orEmpty()
        if (cleanKind.isNotEmpty()) {
            whereClauses.add("kind = ?")
            args.add(cleanKind)
        }

        val cleanQuery = query.trim()
        if (cleanQuery.isNotEmpty()) {
            val escaped = "%${AgentCacheGuard.escapeSqlLike(cleanQuery)}%"
            whereClauses.add(
                "(" +
                    "name LIKE ? ESCAPE '\\' OR " +
                    "normalized_name LIKE ? ESCAPE '\\' OR " +
                    "category LIKE ? ESCAPE '\\' OR " +
                    "district LIKE ? ESCAPE '\\' OR " +
                    "address LIKE ? ESCAPE '\\' OR " +
                    "tags_json LIKE ? ESCAPE '\\' OR " +
                    "summary LIKE ? ESCAPE '\\'" +
                    ")"
            )
            repeat(7) { args.add(escaped) }
        }

        val whereSql = if (whereClauses.isEmpty()) "" else "WHERE ${whereClauses.joinToString(" AND ")}"
        val sql = """
            SELECT profile_key, name, normalized_name, city, kind, category, district, address,
                   rating, average_price, opening_hours, tel, lat, lng, sources_json, tags_json,
                   summary, last_accessed_at, updated_at
            FROM $TABLE_SHOP_PROFILES
            $whereSql
            ORDER BY last_accessed_at DESC, updated_at DESC
            LIMIT ?
        """.trimIndent()
        args.add(safeLimit.toString())

        val results = mutableListOf<ShopProfileRecord>()
        readableDatabase.rawQuery(sql, args.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                results.add(
                    ShopProfileRecord(
                        profileKey = c.getString(0),
                        name = c.getString(1),
                        normalizedName = c.getString(2),
                        city = c.getString(3),
                        kind = c.getString(4),
                        category = c.getString(5),
                        district = c.getString(6),
                        address = c.getString(7),
                        rating = if (c.isNull(8)) null else c.getDouble(8),
                        averagePrice = c.getString(9),
                        openingHours = c.getString(10),
                        tel = c.getString(11),
                        lat = if (c.isNull(12)) null else c.getDouble(12),
                        lng = if (c.isNull(13)) null else c.getDouble(13),
                        sources = AgentCacheGuard.jsonToStringList(c.getString(14)),
                        tags = AgentCacheGuard.jsonToStringList(c.getString(15)),
                        summary = c.getString(16),
                        lastAccessedAt = c.getLong(17),
                        updatedAt = c.getLong(18)
                    )
                )
            }
        }

        if (results.isNotEmpty()) {
            val db = writableDatabase
            db.beginTransaction()
            try {
                val cv = ContentValues().apply { put("last_accessed_at", nowMs) }
                for (r in results) {
                    db.update(TABLE_SHOP_PROFILES, cv, "profile_key = ?", arrayOf(r.profileKey))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

        return results.map { it.copy(lastAccessedAt = nowMs) }
    }

    @Synchronized
    override fun getShopProfileCount(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE_SHOP_PROFILES", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    @Synchronized
    override fun clearShopProfiles() {
        writableDatabase.delete(TABLE_SHOP_PROFILES, null, null)
    }

    @Synchronized
    override fun getDailyPlatformCount(platform: String, dayKey: String): Int {
        val norm = platform.trim().lowercase()
        readableDatabase.rawQuery(
            "SELECT count FROM $TABLE_PLATFORM_QUOTA WHERE platform = ? AND day_key = ? LIMIT 1",
            arrayOf(norm, dayKey)
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    @Synchronized
    override fun tryConsumePlatformQuota(
        platform: String,
        dailyLimit: Int,
        dayKey: String,
        nowMs: Long
    ): Boolean {
        val norm = platform.trim().lowercase()
        val db = writableDatabase
        db.beginTransaction()
        try {
            val current = getDailyPlatformCount(norm, dayKey)
            if (dailyLimit > 0 && current >= dailyLimit) {
                return false
            }
            val values = ContentValues().apply {
                put("platform", norm)
                put("day_key", dayKey)
                put("count", current + 1)
                put("updated_at", nowMs)
            }
            db.insertWithOnConflict(TABLE_PLATFORM_QUOTA, null, values, SQLiteDatabase.CONFLICT_REPLACE)
            // Keep table lean by deleting rows older than current day
            db.delete(TABLE_PLATFORM_QUOTA, "day_key < ?", arrayOf(dayKey))
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    override fun getCacheStats(dayKey: String): CacheStats {
        val now = System.currentTimeMillis()
        val toolCount = readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM $TABLE_TOOL_CACHE WHERE expires_at > ?",
            arrayOf(now.toString())
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

        val shopCount = getShopProfileCount()
        val xhsCount = getDailyPlatformCount("xhs", dayKey)
        val dpCount = getDailyPlatformCount("dianping", dayKey)
        val dbBytes = runCatching { appContext.getDatabasePath(DB_NAME).length() }.getOrDefault(0L)

        return CacheStats(
            toolCacheCount = toolCount,
            shopProfileCount = shopCount,
            xhsDailyCount = xhsCount,
            dianpingDailyCount = dpCount,
            dbSizeBytes = dbBytes
        )
    }

    @Synchronized
    override fun clearAllCaches() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_TOOL_CACHE, null, null)
            db.delete(TABLE_SHOP_PROFILES, null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    companion object {
        const val DB_NAME = "food_agent_local.db"
        const val DB_VERSION = 1

        private const val TABLE_TOOL_CACHE = "tool_cache"
        private const val TABLE_SHOP_PROFILES = "shop_profiles"
        private const val TABLE_PLATFORM_QUOTA = "platform_quota"

        /**
         * Exposed for static unit-test verification that FTS5 / VIRTUAL TABLE is never used.
         */
        val SCHEMA_STATEMENTS: List<String> = listOf(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_TOOL_CACHE (
                cache_key TEXT PRIMARY KEY,
                tool_name TEXT NOT NULL,
                payload_json TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                expires_at INTEGER NOT NULL
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS idx_tool_cache_expires ON $TABLE_TOOL_CACHE(expires_at)",
            """
            CREATE TABLE IF NOT EXISTS $TABLE_SHOP_PROFILES (
                profile_key TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                normalized_name TEXT NOT NULL,
                city TEXT NOT NULL DEFAULT '',
                kind TEXT NOT NULL DEFAULT 'restaurant',
                category TEXT NOT NULL DEFAULT '',
                district TEXT NOT NULL DEFAULT '',
                address TEXT NOT NULL DEFAULT '',
                rating REAL,
                average_price TEXT NOT NULL DEFAULT '',
                opening_hours TEXT NOT NULL DEFAULT '',
                tel TEXT NOT NULL DEFAULT '',
                lat REAL,
                lng REAL,
                sources_json TEXT NOT NULL DEFAULT '[]',
                tags_json TEXT NOT NULL DEFAULT '[]',
                summary TEXT NOT NULL DEFAULT '',
                last_accessed_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS idx_shop_profiles_lru ON $TABLE_SHOP_PROFILES(last_accessed_at DESC, updated_at DESC)",
            "CREATE INDEX IF NOT EXISTS idx_shop_profiles_city_name ON $TABLE_SHOP_PROFILES(city, normalized_name)",
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PLATFORM_QUOTA (
                platform TEXT NOT NULL,
                day_key TEXT NOT NULL,
                count INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL,
                PRIMARY KEY (platform, day_key)
            )
            """.trimIndent()
        )
    }
}

/**
 * Pure JVM `AgentCacheStore` implementation mirroring `LocalAgentDatabase` semantics for unit tests.
 */
class InMemoryAgentCacheStore(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) : AgentCacheStore {

    private data class CacheEntry(
        val toolName: String,
        val payloadJson: String,
        val createdAt: Long,
        val expiresAt: Long
    )

    private val toolCache = LinkedHashMap<String, CacheEntry>()
    private val shopProfiles = LinkedHashMap<String, ShopProfileRecord>()
    private val platformQuotas = LinkedHashMap<Pair<String, String>, Int>()

    override fun buildCacheKey(toolName: String, canonicalParamsJson: String): String {
        if (canonicalParamsJson.contains("\$current_gps", ignoreCase = true)) {
            return "NO_CACHE_\$current_gps_${toolName.trim().lowercase()}"
        }
        return AgentCacheGuard.sha256Hex("${toolName.trim().lowercase()}|$canonicalParamsJson")
    }

    @Synchronized
    override fun getToolCache(cacheKey: String, nowMs: Long): String? {
        if (cacheKey.isBlank() || cacheKey.contains("\$current_gps", ignoreCase = true)) return null
        val entry = toolCache[cacheKey] ?: return null
        if (entry.expiresAt <= nowMs) {
            toolCache.remove(cacheKey)
            return null
        }
        return entry.payloadJson
    }

    @Synchronized
    override fun putToolCache(
        cacheKey: String,
        toolName: String,
        payloadJson: String,
        ttlMs: Long,
        nowMs: Long
    ): Boolean {
        if (ttlMs <= 0L || cacheKey.isBlank() || toolName.isBlank()) return false
        if (AgentCacheGuard.isForbiddenToCache(cacheKey, payloadJson)) return false
        toolCache[cacheKey] = CacheEntry(
            toolName = toolName.trim().lowercase(),
            payloadJson = payloadJson,
            createdAt = nowMs,
            expiresAt = nowMs + ttlMs
        )
        return true
    }

    @Synchronized
    override fun purgeExpiredCache(nowMs: Long): Int {
        val before = toolCache.size
        val iter = toolCache.entries.iterator()
        while (iter.hasNext()) {
            if (iter.next().value.expiresAt <= nowMs) iter.remove()
        }
        return before - toolCache.size
    }

    @Synchronized
    override fun clearToolCache() {
        toolCache.clear()
    }

    @Synchronized
    override fun upsertShopProfile(record: ShopProfileRecord, nowMs: Long) {
        upsertShopProfiles(listOf(record), nowMs)
    }

    @Synchronized
    override fun upsertShopProfiles(records: List<ShopProfileRecord>, nowMs: Long) {
        for (record in records) {
            if (record.profileKey.isBlank() || record.name.isBlank()) continue
            val normalized = record.copy(
                kind = record.kind.ifBlank { "restaurant" },
                lastAccessedAt = if (record.lastAccessedAt > 0L) record.lastAccessedAt else nowMs,
                updatedAt = if (record.updatedAt > 0L) record.updatedAt else nowMs
            )
            shopProfiles[normalized.profileKey] = normalized
        }
        if (shopProfiles.size > AgentCacheStore.MAX_SHOP_PROFILES) {
            val keepKeys = shopProfiles.values
                .sortedWith(
                    compareByDescending<ShopProfileRecord> { it.lastAccessedAt }
                        .thenByDescending { it.updatedAt }
                )
                .take(AgentCacheStore.MAX_SHOP_PROFILES)
                .map { it.profileKey }
                .toHashSet()
            shopProfiles.keys.retainAll(keepKeys)
        }
    }

    @Synchronized
    override fun searchShopProfiles(
        query: String,
        city: String,
        kind: String?,
        limit: Int,
        nowMs: Long
    ): List<ShopProfileRecord> {
        val safeLimit = limit.coerceIn(1, 50)
        val cleanCity = city.trim().lowercase()
        val cleanKind = kind?.trim().orEmpty()
        val cleanQuery = query.trim().lowercase()

        val matched = shopProfiles.values
            .filter { r ->
                val cityOk = cleanCity.isEmpty() ||
                    r.city.lowercase().contains(cleanCity) ||
                    r.address.lowercase().contains(cleanCity)
                val kindOk = cleanKind.isEmpty() || r.kind == cleanKind
                val queryOk = cleanQuery.isEmpty() ||
                    r.name.lowercase().contains(cleanQuery) ||
                    r.normalizedName.lowercase().contains(cleanQuery) ||
                    r.category.lowercase().contains(cleanQuery) ||
                    r.district.lowercase().contains(cleanQuery) ||
                    r.address.lowercase().contains(cleanQuery) ||
                    r.tags.any { it.lowercase().contains(cleanQuery) } ||
                    r.summary.lowercase().contains(cleanQuery)
                cityOk && kindOk && queryOk
            }
            .sortedWith(
                compareByDescending<ShopProfileRecord> { it.lastAccessedAt }
                    .thenByDescending { it.updatedAt }
            )
            .take(safeLimit)

        return matched.map { r ->
            val touched = r.copy(lastAccessedAt = nowMs)
            shopProfiles[touched.profileKey] = touched
            touched
        }
    }

    @Synchronized
    override fun getShopProfileCount(): Int = shopProfiles.size

    @Synchronized
    override fun clearShopProfiles() {
        shopProfiles.clear()
    }

    @Synchronized
    override fun getDailyPlatformCount(platform: String, dayKey: String): Int {
        return platformQuotas[platform.trim().lowercase() to dayKey] ?: 0
    }

    @Synchronized
    override fun tryConsumePlatformQuota(
        platform: String,
        dailyLimit: Int,
        dayKey: String,
        nowMs: Long
    ): Boolean {
        val norm = platform.trim().lowercase()
        val key = norm to dayKey
        val current = platformQuotas[key] ?: 0
        if (dailyLimit > 0 && current >= dailyLimit) {
            return false
        }
        platformQuotas[key] = current + 1
        return true
    }

    @Synchronized
    override fun getCacheStats(dayKey: String): CacheStats {
        val now = clockMs()
        val validTools = toolCache.values.count { it.expiresAt > now }
        val approxBytes = toolCache.values.sumOf { it.payloadJson.length.toLong() } +
            shopProfiles.values.sumOf { (it.name.length + it.address.length + it.summary.length).toLong() }
        return CacheStats(
            toolCacheCount = validTools,
            shopProfileCount = shopProfiles.size,
            xhsDailyCount = getDailyPlatformCount("xhs", dayKey),
            dianpingDailyCount = getDailyPlatformCount("dianping", dayKey),
            dbSizeBytes = approxBytes
        )
    }

    @Synchronized
    override fun clearAllCaches() {
        toolCache.clear()
        shopProfiles.clear()
    }
}
