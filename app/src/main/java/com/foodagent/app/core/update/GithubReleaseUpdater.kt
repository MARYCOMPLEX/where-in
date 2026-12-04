package com.foodagent.app.core.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * SemVer 2.0.0 parser and comparator (`v1.3.0-beta.1 < v1.3.0 < v1.3.1 < v2.0.0`).
 */
data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null
) : Comparable<SemVer> {

    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        if (preRelease == other.preRelease) return 0
        if (preRelease == null) return 1
        if (other.preRelease == null) return -1

        val aParts = preRelease.split(".")
        val bParts = other.preRelease.split(".")
        val maxLen = maxOf(aParts.size, bParts.size)
        for (i in 0 until maxLen) {
            if (i >= aParts.size) return -1
            if (i >= bParts.size) return 1
            val aNum = aParts[i].toIntOrNull()
            val bNum = bParts[i].toIntOrNull()
            val cmp = when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                aNum != null -> -1 // numeric identifiers always have lower precedence than non-numeric
                bNum != null -> 1
                else -> aParts[i].compareTo(bParts[i])
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    companion object {
        private val SEMVER_REGEX = Regex("^[vV]?(\\d+)\\.(\\d+)(?:\\.(\\d+))?(?:-([0-9A-Za-z.-]+))?(?:\\+.*)?$")

        fun parse(raw: String): SemVer? {
            val m = SEMVER_REGEX.matchEntire(raw.trim()) ?: return null
            val major = m.groupValues[1].toIntOrNull() ?: return null
            val minor = m.groupValues[2].toIntOrNull() ?: return null
            val patch = m.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            val pre = m.groupValues[4].takeIf { it.isNotBlank() }
            return SemVer(major, minor, patch, pre)
        }
    }
}

data class GithubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val bodyMarkdown: String,
    val publishedAt: String,
    val htmlUrl: String,
    val isPrerelease: Boolean,
    val apkName: String?,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long,
    val sha256AssetUrl: String?
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: GithubReleaseInfo) : UpdateCheckResult
    data class UpToDate(val latestRelease: GithubReleaseInfo) : UpdateCheckResult
    data object NoReleasesPublished : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

sealed interface ApkDownloadOutcome {
    data class Ready(val apkFile: File, val verifiedSha256: Boolean) : ApkDownloadOutcome
    data class Failed(val message: String) : ApkDownloadOutcome
}

/**
 * Pure on-device GitHub Releases update checker & streaming APK downloader with optional SHA-256
 * verification. Strictly HTTPS-only in production (configurable localhost override for JVM unit tests).
 */
class GithubReleaseUpdater(
    private val owner: String,
    private val repo: String,
    private val apiBaseUrl: String = DEFAULT_GITHUB_API_BASE,
    private val allowLocalhostHttpForTests: Boolean = false,
    private val client: OkHttpClient = defaultOkHttpClient()
) {
    private val activeDownloadCall = AtomicReference<Call?>(null)

    fun cancelActiveDownload() {
        activeDownloadCall.getAndSet(null)?.cancel()
    }

    fun repositoryUrl(): String = "https://github.com/$owner/$repo"

    fun releasesPageUrl(): String = "https://github.com/$owner/$repo/releases"

    fun changelogUrl(): String = "https://github.com/$owner/$repo/blob/main/CHANGELOG.md"

    suspend fun checkLatestRelease(currentVersionName: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        val currentSemVer = SemVer.parse(currentVersionName) ?: SemVer(0, 0, 0)
        val base = apiBaseUrl.trimEnd('/')
        val latestUrl = "$base/repos/$owner/$repo/releases/latest"

        val latestResp = runCatching { executeGetJson(latestUrl, currentVersionName) }
            .getOrElse { err ->
                return@withContext UpdateCheckResult.Error(friendlyNetworkError(err))
            }

        val releaseObj: JSONObject? = when (latestResp.code) {
            200 -> runCatching { JSONObject(latestResp.body) }.getOrNull()
            404 -> {
                // Repo may only have prereleases or zero releases yet -> check /releases?per_page=3
                val listResp = runCatching {
                    executeGetJson("$base/repos/$owner/$repo/releases?per_page=3", currentVersionName)
                }.getOrElse { err ->
                    return@withContext UpdateCheckResult.Error(friendlyNetworkError(err))
                }
                if (listResp.code == 404) {
                    return@withContext UpdateCheckResult.NoReleasesPublished
                }
                if (listResp.code != 200) {
                    return@withContext UpdateCheckResult.Error(friendlyHttpError(listResp.code))
                }
                val arr = runCatching { JSONArray(listResp.body) }.getOrNull()
                if (arr == null || arr.length() == 0) {
                    return@withContext UpdateCheckResult.NoReleasesPublished
                }
                var picked: JSONObject? = null
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    if (!item.optBoolean("draft", false)) {
                        picked = item
                        break
                    }
                }
                if (picked == null) return@withContext UpdateCheckResult.NoReleasesPublished
                picked
            }
            else -> return@withContext UpdateCheckResult.Error(friendlyHttpError(latestResp.code))
        }

        if (releaseObj == null) {
            return@withContext UpdateCheckResult.Error("GitHub Release 数据解析失败")
        }

        val info = parseReleaseJson(releaseObj)
            ?: return@withContext UpdateCheckResult.Error("未解析到有效的版本号信息")
        val remoteSemVer = SemVer.parse(info.versionName)
            ?: return@withContext UpdateCheckResult.Error("远端版本标签「${info.tagName}」不符合 SemVer 规范")

        if (remoteSemVer > currentSemVer) {
            UpdateCheckResult.UpdateAvailable(info)
        } else {
            UpdateCheckResult.UpToDate(info)
        }
    }

    suspend fun downloadAndVerifyApk(
        release: GithubReleaseInfo,
        updatesDir: File,
        currentVersionName: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        onVerifying: () -> Unit = {}
    ): ApkDownloadOutcome = withContext(Dispatchers.IO) {
        val downloadUrl = release.apkDownloadUrl?.trim().orEmpty()
        if (downloadUrl.isEmpty()) {
            return@withContext ApkDownloadOutcome.Failed("该 Release 未附带可下载的 APK 文件，请前往 GitHub 页面查看。")
        }
        if (!isAllowedDownloadUrl(downloadUrl)) {
            return@withContext ApkDownloadOutcome.Failed("安全校验拒绝：APK 下载链接必须为受信任的 HTTPS 地址。")
        }

        // Optional SHA-256 checksum lookup from companion SHA256SUMS.txt
        val expectedSha256 = release.sha256AssetUrl
            ?.takeIf { isAllowedDownloadUrl(it) }
            ?.let { sumUrl ->
                runCatching {
                    val resp = executeGetJson(sumUrl, currentVersionName)
                    if (resp.code == 200) parseExpectedSha256(resp.body, release.apkName.orEmpty()) else null
                }.getOrNull()
            }

        updatesDir.mkdirs()
        // Keep cache clean by deleting older APKs/partials
        updatesDir.listFiles()?.forEach { f ->
            if (f.isFile && (f.name.endsWith(".part") || f.name.endsWith(".apk"))) {
                runCatching { f.delete() }
            }
        }

        val safeApkName = (release.apkName ?: "where-in-${release.tagName}.apk")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }
        val partFile = File(updatesDir, "$safeApkName.part")
        val finalFile = File(updatesDir, safeApkName)

        val request = Request.Builder()
            .url(downloadUrl)
            .header("User-Agent", "WhereIn-Android/$currentVersionName")
            .get()
            .build()

        val call = client.newCall(request)
        activeDownloadCall.set(call)

        try {
            val response = call.execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ApkDownloadOutcome.Failed("下载安装包失败（HTTP ${resp.code}），可改用浏览器打开 GitHub Release 下载。")
                }
                val body = resp.body ?: return@withContext ApkDownloadOutcome.Failed("下载响应为空")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastEmitMs = 0L

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 100L || (totalBytes > 0L && downloaded >= totalBytes)) {
                                lastEmitMs = now
                                onProgress(downloaded, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded <= 0L) {
                    runCatching { partFile.delete() }
                    return@withContext ApkDownloadOutcome.Failed("下载文件为空，请重试。")
                }

                onVerifying()
                val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                if (expectedSha256 != null && !actualHex.equals(expectedSha256, ignoreCase = true)) {
                    runCatching { partFile.delete() }
                    return@withContext ApkDownloadOutcome.Failed("安装包 SHA-256 完整性校验失败，已自动拦截安装。")
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                ApkDownloadOutcome.Ready(apkFile = finalFile, verifiedSha256 = expectedSha256 != null)
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            runCatching { partFile.delete() }
            throw ce
        } catch (e: Exception) {
            runCatching { partFile.delete() }
            if (call.isCanceled()) {
                ApkDownloadOutcome.Failed("已取消下载")
            } else {
                ApkDownloadOutcome.Failed(friendlyNetworkError(e))
            }
        } finally {
            activeDownloadCall.compareAndSet(call, null)
        }
    }

    internal fun parseReleaseJson(obj: JSONObject): GithubReleaseInfo? {
        val tagName = obj.optString("tag_name", "").trim()
        if (tagName.isEmpty()) return null
        val versionName = tagName.removePrefix("v").removePrefix("V")
        val title = obj.optString("name", "").trim().ifEmpty { "食途 · Where-In $tagName" }
        val body = obj.optString("body", "").trim()
        val publishedAt = obj.optString("published_at", "").trim().take(10)
        val htmlUrl = obj.optString("html_url", "").trim().ifEmpty { releasesPageUrl() }
        val isPrerelease = obj.optBoolean("prerelease", false)

        val assetsArr = obj.optJSONArray("assets")
        val apks = mutableListOf<Triple<String, String, Long>>()
        var sha256Url: String? = null
        if (assetsArr != null) {
            for (i in 0 until assetsArr.length()) {
                val a = assetsArr.optJSONObject(i) ?: continue
                val name = a.optString("name", "").trim()
                val dlUrl = a.optString("browser_download_url", "").trim()
                val size = a.optLong("size", 0L)
                if (name.isEmpty() || dlUrl.isEmpty()) continue
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apks.add(Triple(name, dlUrl, size))
                } else if (name.equals("SHA256SUMS.txt", ignoreCase = true) || name.lowercase(Locale.US).contains("sha256")) {
                    sha256Url = dlUrl
                }
            }
        }

        // Priority: signed release APK > non-unsigned APK > any APK
        val chosenApk = apks.firstOrNull { (name, _, _) ->
            val lower = name.lowercase(Locale.US)
            "release" in lower && "unsigned" !in lower
        } ?: apks.firstOrNull { (name, _, _) ->
            "unsigned" !in name.lowercase(Locale.US)
        } ?: apks.firstOrNull()

        return GithubReleaseInfo(
            tagName = tagName,
            versionName = versionName,
            title = title,
            bodyMarkdown = body,
            publishedAt = publishedAt,
            htmlUrl = htmlUrl,
            isPrerelease = isPrerelease,
            apkName = chosenApk?.first,
            apkDownloadUrl = chosenApk?.second,
            apkSizeBytes = chosenApk?.third ?: 0L,
            sha256AssetUrl = sha256Url
        )
    }

    internal fun parseExpectedSha256(sumsText: String, targetApkName: String): String? {
        val cleanTarget = targetApkName.trim()
        val lines = sumsText.replace("\r\n", "\n").split("\n")
        val regex = Regex("^([0-9a-fA-F]{64})\\s+\\*?(.+)$")
        var fallbackHash: String? = null
        for (line in lines) {
            val m = regex.matchEntire(line.trim()) ?: continue
            val hash = m.groupValues[1].lowercase(Locale.US)
            val file = m.groupValues[2].trim().substringAfterLast('/')
            if (cleanTarget.isNotEmpty() && file.equals(cleanTarget, ignoreCase = true)) {
                return hash
            }
            if (file.endsWith(".apk", ignoreCase = true) && fallbackHash == null) {
                fallbackHash = hash
            }
        }
        return fallbackHash
    }

    internal fun isAllowedDownloadUrl(rawUrl: String): Boolean {
        val parsed = rawUrl.toHttpUrlOrNull() ?: return false
        val host = parsed.host.lowercase(Locale.US)
        if (allowLocalhostHttpForTests && (host == "127.0.0.1" || host == "localhost" || host == "::1")) {
            return true
        }
        if (parsed.scheme != "https") return false
        return host == "github.com" ||
            host == "api.github.com" ||
            host.endsWith(".githubusercontent.com")
    }

    private data class HttpResp(val code: Int, val body: String)

    private fun executeGetJson(url: String, currentVersionName: String): HttpResp {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "WhereIn-Android/$currentVersionName")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            return HttpResp(resp.code, resp.body?.string().orEmpty())
        }
    }

    private fun friendlyHttpError(code: Int): String = when (code) {
        403, 429 -> "GitHub API 访问频率受限，请稍后重试或点击在浏览器查看 Release。"
        in 500..599 -> "GitHub 服务暂时繁忙（HTTP $code），请稍后再试。"
        else -> "检查更新失败（HTTP $code），请检查网络后重试。"
    }

    private fun friendlyNetworkError(err: Throwable): String {
        val msg = err.message.orEmpty().lowercase(Locale.US)
        return when {
            "timeout" in msg || "timed out" in msg -> "连接 GitHub 超时，请检查网络或切换线路后重试。"
            "unable to resolve host" in msg || "unknownhost" in msg -> "无法解析 GitHub 域名，请检查网络连接。"
            else -> "检查更新异常：${err.message?.take(60) ?: "网络连接失败"}"
        }
    }

    companion object {
        const val DEFAULT_GITHUB_API_BASE = "https://api.github.com"

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
