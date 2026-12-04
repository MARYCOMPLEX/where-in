package com.foodagent.app.agent

import com.foodagent.app.core.agent.DebugLogLevel
import com.foodagent.app.core.agent.DebugLogRecorder
import com.foodagent.app.core.model.AppConfig
import com.foodagent.app.core.storage.LocalRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AppDebugLoggerTest {

    @Test
    fun disabledModeCapturesOnlyWarningsAndErrors_whileEnabledModePersistsFullTraceAndRotates() {
        val tempDir = Files.createTempDirectory("wherein_debug_test_").toFile()
        try {
            val recorder = DebugLogRecorder(
                logDir = tempDir,
                secretRedactor = { it.replace("MY_SUPER_SECRET_KEY", "[KEY]") },
                maxFileBytes = 320L,
                maxMemoryLines = 100
            )

            // Disabled by default: INFO/DEBUG skipped, ERROR recorded
            assertFalse(recorder.isEnabled)
            recorder.d("WEBVIEW", "ignored debug event")
            recorder.i("TOOL", "ignored info event")
            recorder.e("AGENT", "critical failure occurred")
            assertEquals(1, recorder.stats().memoryLineCount)

            // Enable detailed mode: all levels persisted + rotated once exceeding maxFileBytes
            recorder.setEnabled(true)
            assertTrue(recorder.isEnabled)
            repeat(12) { idx ->
                recorder.i("WEBVIEW", "loadUrl https://www.xiaohongshu.com/explore/note_$idx vw=1440 vh=960")
                recorder.d("TOOL", "done xhs_note_comments idx=$idx elapsed=2100ms")
                recorder.i("LLM", "round=$idx finish=stop tokens=4200")
            }

            val activeFile = File(tempDir, DebugLogRecorder.ACTIVE_LOG_FILENAME)
            val backupFile = File(tempDir, DebugLogRecorder.BACKUP_LOG_FILENAME)
            assertTrue("Active debug log file must exist", activeFile.exists())
            assertTrue("Backup rotated log file must exist after crossing maxFileBytes", backupFile.exists())

            val persisted = recorder.readPersistedLogs()
            assertTrue(persisted.contains("note_11"))
            assertTrue(persisted.contains("xhs_note_comments"))

            // Verify category group filters
            val webViewOnly = recorder.formatMemoryLogs(categoryFilter = "WEBVIEW")
            assertTrue(webViewOnly.contains("[I/WEBVIEW]"))
            assertFalse(webViewOnly.contains("[I/LLM]"))

            val errorsOnly = recorder.formatMemoryLogs(errorsOnly = true)
            assertTrue(errorsOnly.contains("critical failure occurred"))
            assertFalse(errorsOnly.contains("xhs_note_comments"))

            // Clear removes both memory and disk files
            recorder.clear()
            assertEquals(0, recorder.stats().memoryLineCount)
            assertFalse(activeFile.exists())
            assertFalse(backupFile.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun debugLogRecorderScrubsAllSecretsCookiesAndTokensBeforeMemoryAndDiskWrite() {
        val tempDir = Files.createTempDirectory("wherein_debug_scrub_").toFile()
        try {
            val recorder = DebugLogRecorder(
                logDir = tempDir,
                secretRedactor = { it.replace("AMAP_LIVE_SECRET_999", "[REDACTED]") }
            )
            recorder.setEnabled(true)
            recorder.i(
                "LLM",
                "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.secret " +
                    "sk-proj1234567890abcdef " +
                    "api_key=AMAP_LIVE_SECRET_999 " +
                    "web_session=xhs_cookie_secret " +
                    "dper=dp_cookie_secret " +
                    "xsec_token=AB_secret_xsec_token"
            )
            recorder.w("WEBVIEW", "Cookie: a1=123; web_session=raw_session_val")

            val memoryText = recorder.formatMemoryLogs()
            val diskText = recorder.readPersistedLogs()
            listOf(memoryText, diskText).forEach { txt ->
                assertFalse(txt.contains("eyJhbGciOiJIUzI1NiJ9"))
                assertFalse(txt.contains("sk-proj1234567890abcdef"))
                assertFalse(txt.contains("AMAP_LIVE_SECRET_999"))
                assertFalse(txt.contains("xhs_cookie_secret"))
                assertFalse(txt.contains("dp_cookie_secret"))
                assertFalse(txt.contains("AB_secret_xsec_token"))
                assertFalse(txt.contains("raw_session_val"))
                assertTrue(txt.contains("[REDACTED]"))
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun localRepositoryPersistsDebugModeToggle() = runTest {
        val tempDir = Files.createTempDirectory("wherein_repo_debug_").toFile()
        try {
            val repo = LocalRepository(tempDir)
            val initial = repo.loadConfig()
            assertFalse("Debug mode should default to false", initial.debugModeEnabled)

            repo.saveConfig(initial.copy(debugModeEnabled = true))
            val reloaded = repo.loadConfig()
            assertTrue("Debug mode toggle must persist across reloads", reloaded.debugModeEnabled)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
