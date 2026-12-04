package com.foodagent.app.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

enum class ApkInstallLaunchOutcome {
    LAUNCHED,
    NEEDS_UNKNOWN_SOURCE_PERMISSION,
    FILE_MISSING,
    FAILED
}

/**
 * Android 8.0+ (`minSdk = 26`) FileProvider-backed APK installer helper.
 */
object ApkInstaller {

    fun canRequestPackageInstalls(context: Context): Boolean {
        return runCatching {
            context.packageManager.canRequestPackageInstalls()
        }.getOrDefault(false)
    }

    fun openUnknownSourcesSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun launchApkInstall(context: Context, apkFile: File): ApkInstallLaunchOutcome {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return ApkInstallLaunchOutcome.FILE_MISSING
        }
        if (!canRequestPackageInstalls(context)) {
            return ApkInstallLaunchOutcome.NEEDS_UNKNOWN_SOURCE_PERMISSION
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ApkInstallLaunchOutcome.LAUNCHED
        }.getOrElse {
            ApkInstallLaunchOutcome.FAILED
        }
    }
}
