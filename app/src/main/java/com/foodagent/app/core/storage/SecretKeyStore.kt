package com.foodagent.app.core.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import okhttp3.Interceptor
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

interface SecretBackingStore {
    val isPersistentEncrypted: Boolean
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
    fun clear()
}

class InMemorySecretBackingStore : SecretBackingStore {
    private val map = ConcurrentHashMap<String, String>()
    override val isPersistentEncrypted: Boolean = false

    override fun getString(key: String): String? = map[key]

    override fun putString(key: String, value: String?) {
        if (value == null) {
            map.remove(key)
        } else {
            map[key] = value
        }
    }

    override fun clear() {
        map.clear()
    }
}

/**
 * Hardware/KeyStore-backed `EncryptedSharedPreferences` store.
 *
 * D4 security invariant: if AndroidKeyStore / EncryptedSharedPreferences is unavailable on a
 * restricted device/emulator, this store NEVER falls back to plaintext SharedPreferences XML on
 * disk — it degrades strictly to in-memory storage and sets `isPersistentEncrypted = false`.
 */
internal class EncryptedPrefsSecretBackingStore(context: Context) : SecretBackingStore {
    private val encryptedPrefs: SharedPreferences?
    private val memoryFallback = InMemorySecretBackingStore()

    override val isPersistentEncrypted: Boolean

    init {
        val opened = runCatching {
            val masterKey = MasterKey.Builder(context.applicationContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context.applicationContext,
                PREF_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrNull()
        encryptedPrefs = opened
        isPersistentEncrypted = opened != null
    }

    override fun getString(key: String): String? {
        val prefs = encryptedPrefs ?: return memoryFallback.getString(key)
        return runCatching { prefs.getString(key, null) }.getOrElse { memoryFallback.getString(key) }
    }

    override fun putString(key: String, value: String?) {
        val prefs = encryptedPrefs
        if (prefs == null) {
            memoryFallback.putString(key, value)
            return
        }
        val written = runCatching {
            prefs.edit().apply {
                if (value == null) remove(key) else putString(key, value)
            }.apply()
            true
        }.getOrDefault(false)
        if (!written) {
            memoryFallback.putString(key, value)
        }
    }

    override fun clear() {
        val prefs = encryptedPrefs
        if (prefs != null) {
            runCatching { prefs.edit().clear().apply() }
        }
        memoryFallback.clear()
    }

    companion object {
        private const val PREF_NAME = "food_agent_secrets_enc_v1"
    }
}

/**
 * Exclusive encrypted vault for `llmApiKey` and `amapApiKey`.
 *
 * Security invariants (D4):
 * - Keys are NEVER written to `config.json`, `sessions/` JSON files, SQLite, or Logcat.
 * - Keys are only released when the outbound URL strictly matches the authorized HTTPS origin
 *   (`llmBaseUrl` for LLM key; `https://restapi.amap.com` for Amap Web Service key).
 * - OkHttp interceptors attach credentials only on verified origins and strip them on foreign
 *   hosts (e.g., cross-origin redirects).
 * - `redact()` strips exact stored keys and common secret/cookie patterns from logs and reports.
 */
class SecretKeyStore(
    private val backing: SecretBackingStore,
    private val allowLocalhostHttpForTests: Boolean = false
) {
    constructor(context: Context) : this(
        backing = EncryptedPrefsSecretBackingStore(context),
        allowLocalhostHttpForTests = false
    )

    val isPersistentEncrypted: Boolean
        get() = backing.isPersistentEncrypted

    fun getLlmApiKey(): String = backing.getString(KEY_LLM_API)?.trim().orEmpty()

    fun setLlmApiKey(apiKey: String) {
        val cleaned = apiKey.trim()
        backing.putString(KEY_LLM_API, cleaned.ifEmpty { null })
    }

    fun hasLlmApiKey(): Boolean = getLlmApiKey().isNotEmpty()

    fun getAmapApiKey(): String = backing.getString(KEY_AMAP_API)?.trim().orEmpty()

    fun setAmapApiKey(apiKey: String) {
        val cleaned = apiKey.trim()
        backing.putString(KEY_AMAP_API, cleaned.ifEmpty { null })
    }

    fun hasAmapApiKey(): Boolean = getAmapApiKey().isNotEmpty()

    fun clearAll() {
        backing.clear()
    }

    /**
     * Releases `llmApiKey` ONLY if `requestUrl` and `configuredBaseUrl` share the exact same
     * scheme + host + effective port, and use HTTPS (or localhost HTTP solely when
     * `allowLocalhostHttpForTests = true`).
     */
    fun getLlmApiKeyForUrl(requestUrl: String, configuredBaseUrl: String): String? {
        val key = getLlmApiKey()
        if (key.isEmpty()) return null
        val reqOrigin = parseOrigin(requestUrl) ?: return null
        val cfgOrigin = parseOrigin(configuredBaseUrl) ?: return null
        if (!isSchemeAllowed(reqOrigin)) return null
        if (!isSchemeAllowed(cfgOrigin)) return null
        if (reqOrigin != cfgOrigin) return null
        return key
    }

    /**
     * Releases `amapApiKey` ONLY for `https://restapi.amap.com` (port 443).
     * When `allowLocalhostHttpForTests = true`, also allows `http://127.0.0.1:*` /
     * `http://localhost:*` (and https localhost) for MockWebServer unit tests while still rejecting
     * cleartext `http://restapi.amap.com` and any other host.
     */
    fun getAmapApiKeyForUrl(requestUrl: String): String? {
        val key = getAmapApiKey()
        if (key.isEmpty()) return null
        val reqOrigin = parseOrigin(requestUrl) ?: return null
        val isProdAmap = reqOrigin.scheme == "https" &&
            reqOrigin.host == AMAP_API_HOST &&
            reqOrigin.port == 443
        if (isProdAmap) return key
        if (allowLocalhostHttpForTests && isLocalhost(reqOrigin.host) && (reqOrigin.scheme == "http" || reqOrigin.scheme == "https")) {
            return key
        }
        return null
    }

    /**
     * OkHttp interceptor attaching `Authorization: Bearer <llmApiKey>` ONLY to requests matching
     * `baseUrlProvider()`, and removing any existing `Authorization` header on non-matching hosts.
     */
    fun createLlmAuthInterceptor(baseUrlProvider: () -> String): Interceptor = Interceptor { chain ->
        val original = chain.request()
        val key = getLlmApiKeyForUrl(original.url.toString(), baseUrlProvider())
        val updated = if (key != null) {
            original.newBuilder()
                .header("Authorization", "Bearer $key")
                .build()
        } else {
            original.newBuilder()
                .removeHeader("Authorization")
                .build()
        }
        chain.proceed(updated)
    }

    /**
     * OkHttp interceptor appending `?key=<amapApiKey>` ONLY to `https://restapi.amap.com` (or
     * localhost in unit tests), and stripping leaked `key` query params on foreign hosts.
     */
    fun createAmapAuthInterceptor(): Interceptor = Interceptor { chain ->
        val original = chain.request()
        val authorizedKey = getAmapApiKeyForUrl(original.url.toString())
        val updated = if (authorizedKey != null) {
            if (original.url.queryParameter("key").isNullOrBlank()) {
                val newUrl = original.url.newBuilder()
                    .addQueryParameter("key", authorizedKey)
                    .build()
                original.newBuilder().url(newUrl).build()
            } else {
                original
            }
        } else {
            val storedAmap = getAmapApiKey()
            val queryKey = original.url.queryParameter("key")
            if (storedAmap.isNotEmpty() && queryKey == storedAmap) {
                val strippedUrl = original.url.newBuilder()
                    .removeAllQueryParameters("key")
                    .build()
                original.newBuilder().url(strippedUrl).build()
            } else {
                original
            }
        }
        chain.proceed(updated)
    }

    /**
     * Redacts stored keys (raw and URL-encoded) plus generic Authorization/key/token/cookie patterns.
     */
    fun redact(raw: String): String {
        if (raw.isEmpty()) return ""
        var out = raw

        val llmKey = getLlmApiKey()
        if (llmKey.length >= 4) {
            out = out.replace(llmKey, "[REDACTED_LLM_KEY]")
            val encoded = runCatching { URLEncoder.encode(llmKey, "UTF-8") }.getOrNull()
            if (!encoded.isNullOrBlank() && encoded != llmKey) {
                out = out.replace(encoded, "[REDACTED_LLM_KEY]")
            }
        }

        val amapKey = getAmapApiKey()
        if (amapKey.length >= 4) {
            out = out.replace(amapKey, "[REDACTED_AMAP_KEY]")
            val encoded = runCatching { URLEncoder.encode(amapKey, "UTF-8") }.getOrNull()
            if (!encoded.isNullOrBlank() && encoded != amapKey) {
                out = out.replace(encoded, "[REDACTED_AMAP_KEY]")
            }
        }

        out = AUTH_BEARER_PATTERN.replace(out, "$1[REDACTED]")
        out = STANDALONE_BEARER_PATTERN.replace(out, "$1[REDACTED]")
        out = QUERY_SECRET_PATTERN.replace(out, "$1[REDACTED]")
        out = SK_TOKEN_PATTERN.replace(out, "[REDACTED_KEY]")
        out = COOKIE_CREDENTIAL_PATTERN.replace(out, "$1[REDACTED_COOKIE]")
        return out
    }

    fun maskForUiDisplay(rawKey: String): String {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) return "未配置"
        if (trimmed.length <= 8) return "••••${trimmed.takeLast(2)}"
        return "${trimmed.take(4)}••••${trimmed.takeLast(4)}"
    }

    private data class ParsedOrigin(
        val scheme: String,
        val host: String,
        val port: Int
    )

    private fun parseOrigin(rawUrl: String): ParsedOrigin? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (scheme != "https" && scheme != "http") return null
            val effectivePort = when {
                uri.port > 0 -> uri.port
                scheme == "https" -> 443
                else -> 80
            }
            ParsedOrigin(scheme = scheme, host = host, port = effectivePort)
        }.getOrNull()
    }

    private fun isSchemeAllowed(origin: ParsedOrigin): Boolean {
        if (origin.scheme == "https") return true
        return allowLocalhostHttpForTests && origin.scheme == "http" && isLocalhost(origin.host)
    }

    private fun isLocalhost(host: String): Boolean {
        val h = host.lowercase()
        if (h == "127.0.0.1" || h == "localhost" || h == "::1" || h == "[::1]") return true
        return runCatching {
            val loopbackName = java.net.InetAddress.getByName("localhost").hostName.lowercase()
            h == loopbackName || java.net.InetAddress.getByName(host).isLoopbackAddress
        }.getOrDefault(false)
    }

    companion object {
        private const val KEY_LLM_API = "llm_api_key"
        private const val KEY_AMAP_API = "amap_web_service_key"
        const val AMAP_API_HOST = "restapi.amap.com"

        private val AUTH_BEARER_PATTERN = Regex(
            "(?i)(authorization\\s*[:=]\\s*bearer\\s+)(?!\\[REDACTED)[^\\s,\"'&;\\r\\n]+"
        )
        private val STANDALONE_BEARER_PATTERN = Regex(
            "(?i)\\b(bearer\\s+)(?!\\[REDACTED)[A-Za-z0-9._\\-]{8,}"
        )
        private val QUERY_SECRET_PATTERN = Regex(
            "(?i)([?&](?:key|api_key|apikey|token|access_token)=)(?!\\[REDACTED)[^&\\s\"'#\\r\\n]+"
        )
        private val SK_TOKEN_PATTERN = Regex(
            "\\bsk-[A-Za-z0-9_\\-]{8,}\\b"
        )
        private val COOKIE_CREDENTIAL_PATTERN = Regex(
            "(?i)((?:cookie|set-cookie|web_session|dper|cticket|lgtoken)\\s*[:=]\\s*)(?!\\[REDACTED)[^;\\s,\"'\\r\\n]+"
        )
    }
}
