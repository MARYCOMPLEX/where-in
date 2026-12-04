package com.foodagent.app.update

import com.foodagent.app.core.update.ApkDownloadOutcome
import com.foodagent.app.core.update.GithubReleaseInfo
import com.foodagent.app.core.update.GithubReleaseUpdater
import com.foodagent.app.core.update.SemVer
import com.foodagent.app.core.update.UpdateCheckResult
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileInputStream
import java.net.InetAddress
import java.security.MessageDigest
import java.util.Properties

class GithubReleaseUpdaterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun semVerParseAndPrecedenceFollowsSemVer2() {
        val ordered = listOf(
            "1.3.0-alpha",
            "1.3.0-alpha.1",
            "1.3.0-beta.1",
            "1.3.0-beta.2",
            "1.3.0-beta.10",
            "1.3.0-rc.1",
            "1.3.0",
            "v1.3.1",
            "V1.4.0+build.42",
            "2.0.0"
        ).map { raw ->
            SemVer.parse(raw) ?: error("Expected valid SemVer for $raw")
        }

        for (i in 0 until ordered.lastIndex) {
            assertTrue(
                "Expected ${ordered[i]} < ${ordered[i + 1]}",
                ordered[i] < ordered[i + 1]
            )
            assertTrue(
                "Expected ${ordered[i + 1]} > ${ordered[i]}",
                ordered[i + 1] > ordered[i]
            )
        }

        assertEquals(SemVer(1, 3, 0), SemVer.parse("v1.3"))
        assertEquals(0, SemVer.parse("v1.3.0")!!.compareTo(SemVer.parse("1.3.0+sha.abc123")!!))
        assertNull(SemVer.parse("latest"))
        assertNull(SemVer.parse(""))
    }

    @Test
    fun downloadUrlAllowlistEnforcesHttpsTrustedHosts() {
        val prodUpdater = GithubReleaseUpdater(owner = "MARYCOMPLEX", repo = "where-in")
        assertTrue(prodUpdater.isAllowedDownloadUrl("https://github.com/MARYCOMPLEX/where-in/releases/download/v1.3.0/where-in.apk"))
        assertTrue(prodUpdater.isAllowedDownloadUrl("https://api.github.com/repos/MARYCOMPLEX/where-in/releases/latest"))
        assertTrue(prodUpdater.isAllowedDownloadUrl("https://objects.githubusercontent.com/github-production-release-asset/123.apk"))
        assertTrue(prodUpdater.isAllowedDownloadUrl("https://release-assets.githubusercontent.com/abc/where-in.apk"))

        assertFalse(prodUpdater.isAllowedDownloadUrl("http://github.com/MARYCOMPLEX/where-in/releases/download/v1.3.0/where-in.apk"))
        assertFalse(prodUpdater.isAllowedDownloadUrl("https://evil.example.com/where-in.apk"))
        assertFalse(prodUpdater.isAllowedDownloadUrl("https://github.com.evil.com/where-in.apk"))
        assertFalse(prodUpdater.isAllowedDownloadUrl("http://127.0.0.1:8080/where-in.apk"))
        assertFalse(prodUpdater.isAllowedDownloadUrl("not-a-url"))

        val testUpdater = GithubReleaseUpdater(
            owner = "MARYCOMPLEX",
            repo = "where-in",
            allowLocalhostHttpForTests = true
        )
        assertTrue(testUpdater.isAllowedDownloadUrl("http://127.0.0.1:8080/where-in.apk"))
        assertFalse(testUpdater.isAllowedDownloadUrl("http://evil.example.com/where-in.apk"))
    }

    @Test
    fun checkLatestReleasePrefersSignedReleaseApkAndDetectsUpdate() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val releaseJson = """
                {
                  "tag_name": "v1.4.0",
                  "name": "食途 · Where-In v1.4.0",
                  "body": "### Added\n- 新增行程导出 PDF",
                  "published_at": "2026-12-10T08:00:00Z",
                  "html_url": "https://github.com/MARYCOMPLEX/where-in/releases/tag/v1.4.0",
                  "prerelease": false,
                  "assets": [
                    {
                      "name": "where-in-v1.4.0-release-unsigned.apk",
                      "browser_download_url": "https://github.com/MARYCOMPLEX/where-in/releases/download/v1.4.0/where-in-v1.4.0-release-unsigned.apk",
                      "size": 12000000
                    },
                    {
                      "name": "where-in-v1.4.0-debug.apk",
                      "browser_download_url": "https://github.com/MARYCOMPLEX/where-in/releases/download/v1.4.0/where-in-v1.4.0-debug.apk",
                      "size": 14000000
                    },
                    {
                      "name": "where-in-v1.4.0-release.apk",
                      "browser_download_url": "https://github.com/MARYCOMPLEX/where-in/releases/download/v1.4.0/where-in-v1.4.0-release.apk",
                      "size": 11800000
                    },
                    {
                      "name": "SHA256SUMS.txt",
                      "browser_download_url": "https://github.com/MARYCOMPLEX/where-in/releases/download/v1.4.0/SHA256SUMS.txt",
                      "size": 128
                    }
                  ]
                }
            """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(200).setBody(releaseJson))

            val updater = GithubReleaseUpdater(
                owner = "MARYCOMPLEX",
                repo = "where-in",
                apiBaseUrl = baseUrl,
                allowLocalhostHttpForTests = true
            )
            val result = updater.checkLatestRelease("1.3.0")
            assertTrue("Expected UpdateAvailable, got $result", result is UpdateCheckResult.UpdateAvailable)
            val info = (result as UpdateCheckResult.UpdateAvailable).release
            assertEquals("v1.4.0", info.tagName)
            assertEquals("1.4.0", info.versionName)
            assertEquals("2026-12-10", info.publishedAt)
            assertEquals("where-in-v1.4.0-release.apk", info.apkName)
            assertEquals(11800000L, info.apkSizeBytes)
            assertNotNull(info.sha256AssetUrl)

            // Same version reports UpToDate
            server.enqueue(MockResponse().setResponseCode(200).setBody(releaseJson))
            val sameResult = updater.checkLatestRelease("1.4.0")
            assertTrue(sameResult is UpdateCheckResult.UpToDate)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun checkLatestReleaseFallsBackToReleasesListOn404AndHandlesEmpty() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val updater = GithubReleaseUpdater(
                owner = "MARYCOMPLEX",
                repo = "where-in",
                apiBaseUrl = baseUrl,
                allowLocalhostHttpForTests = true
            )

            // Case 1: 404 on /latest, empty [] on /releases -> NoReleasesPublished
            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"Not Found"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))
            val emptyRes = updater.checkLatestRelease("1.3.0")
            assertTrue(emptyRes is UpdateCheckResult.NoReleasesPublished)

            // Case 2: 404 on /latest, prerelease + draft in /releases -> picks non-draft prerelease
            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"Not Found"}"""))
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    [
                      {"tag_name": "v9.9.9", "draft": true, "prerelease": false},
                      {"tag_name": "v1.4.0-rc.1", "name": "RC1", "draft": false, "prerelease": true, "assets": []}
                    ]
                    """.trimIndent()
                )
            )
            val preRes = updater.checkLatestRelease("1.3.0")
            assertTrue(preRes is UpdateCheckResult.UpdateAvailable)
            val preInfo = (preRes as UpdateCheckResult.UpdateAvailable).release
            assertEquals("v1.4.0-rc.1", preInfo.tagName)
            assertTrue(preInfo.isPrerelease)

            // Case 3: 403 rate limit -> friendly error
            server.enqueue(MockResponse().setResponseCode(403).setBody("""{"message":"API rate limit exceeded"}"""))
            val rateErr = updater.checkLatestRelease("1.3.0")
            assertTrue(rateErr is UpdateCheckResult.Error)
            assertTrue((rateErr as UpdateCheckResult.Error).message.contains("频率受限"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun downloadAndVerifyApkChecksSha256AndCleansUpOnMismatch() = runBlocking {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val payload = ByteArray(32 * 1024) { idx -> (idx % 251).toByte() }
            val validSha256 = MessageDigest.getInstance("SHA-256")
                .digest(payload)
                .joinToString("") { "%02x".format(it) }

            val apkUrl = "http://127.0.0.1:${server.port}/dl/where-in-v1.4.0-release.apk"
            val shaUrl = "http://127.0.0.1:${server.port}/dl/SHA256SUMS.txt"

            val updater = GithubReleaseUpdater(
                owner = "MARYCOMPLEX",
                repo = "where-in",
                apiBaseUrl = "http://127.0.0.1:${server.port}",
                allowLocalhostHttpForTests = true
            )
            val release = GithubReleaseInfo(
                tagName = "v1.4.0",
                versionName = "1.4.0",
                title = "v1.4.0",
                bodyMarkdown = "",
                publishedAt = "2026-12-10",
                htmlUrl = "https://github.com/MARYCOMPLEX/where-in/releases/tag/v1.4.0",
                isPrerelease = false,
                apkName = "where-in-v1.4.0-release.apk",
                apkDownloadUrl = apkUrl,
                apkSizeBytes = payload.size.toLong(),
                sha256AssetUrl = shaUrl
            )

            // Success with matching SHA-256
            server.enqueue(MockResponse().setResponseCode(200).setBody("$validSha256  where-in-v1.4.0-release.apk\n"))
            server.enqueue(
                MockResponse().setResponseCode(200)
                    .setBody(okio.Buffer().write(payload))
            )

            val updatesDir = tempFolder.newFolder("updates_ok")
            var lastDownloaded = 0L
            var verifiedCallbackHit = false
            val okOutcome = updater.downloadAndVerifyApk(
                release = release,
                updatesDir = updatesDir,
                currentVersionName = "1.3.0",
                onProgress = { dl, _ -> lastDownloaded = dl },
                onVerifying = { verifiedCallbackHit = true }
            )
            assertTrue("Expected Ready, got $okOutcome", okOutcome is ApkDownloadOutcome.Ready)
            val ready = okOutcome as ApkDownloadOutcome.Ready
            assertTrue(ready.verifiedSha256)
            assertTrue(verifiedCallbackHit)
            assertEquals(payload.size.toLong(), lastDownloaded)
            assertTrue(ready.apkFile.exists())
            assertEquals(payload.size.toLong(), ready.apkFile.length())
            assertFalse(File(updatesDir, "${release.apkName}.part").exists())

            // Failure with tampered SHA-256 -> deletes .part and refuses install
            val badSha256 = "0".repeat(64)
            server.enqueue(MockResponse().setResponseCode(200).setBody("$badSha256  where-in-v1.4.0-release.apk\n"))
            server.enqueue(
                MockResponse().setResponseCode(200)
                    .setBody(okio.Buffer().write(payload))
            )
            val badDir = tempFolder.newFolder("updates_bad")
            val failOutcome = updater.downloadAndVerifyApk(
                release = release,
                updatesDir = badDir,
                currentVersionName = "1.3.0",
                onProgress = { _, _ -> }
            )
            assertTrue(failOutcome is ApkDownloadOutcome.Failed)
            assertTrue((failOutcome as ApkDownloadOutcome.Failed).message.contains("SHA-256"))
            assertEquals(0, badDir.listFiles()?.size ?: 0)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun versionPropertiesAndChangelogStayInSync() {
        val candidates = listOf(File("."), File(".."))
        val rootDir = candidates.firstOrNull { File(it, "version.properties").exists() }
            ?: error("Could not locate version.properties in repository root")

        val props = Properties().apply {
            FileInputStream(File(rootDir, "version.properties")).use { load(it) }
        }
        val versionName = props.getProperty("VERSION_NAME").orEmpty().trim()
        val versionCode = props.getProperty("VERSION_CODE").orEmpty().trim().toInt()
        val parsed = SemVer.parse(versionName)
        assertNotNull("VERSION_NAME must be valid SemVer", parsed)
        assertEquals(
            "VERSION_CODE should follow major*10000 + minor*100 + patch",
            parsed!!.major * 10000 + parsed.minor * 100 + parsed.patch,
            versionCode
        )

        val changelogText = File(rootDir, "CHANGELOG.md").readText(Charsets.UTF_8)
        assertTrue(
            "CHANGELOG.md must contain release section ## [$versionName]",
            changelogText.contains("## [$versionName]")
        )
    }
}
