package com.nextv.core.update

import java.io.File

data class AppUpdateRelease(
    val tagName: String,
    val versionName: String,
    val title: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFilename: String,
    val apkSizeBytes: Long,
    val expectedSha256: String?,
    val htmlUrl: String,
    val publishedAt: String?,
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object NotConfigured : AppUpdateState
    data object Checking : AppUpdateState

    data class UpToDate(
        val currentVersion: String,
        val checkedAtEpochMillis: Long,
    ) : AppUpdateState

    data class Available(
        val release: AppUpdateRelease,
    ) : AppUpdateState

    data class Downloading(
        val release: AppUpdateRelease,
        val bytesDownloaded: Long,
        val totalBytes: Long,
    ) : AppUpdateState {
        val progressFraction: Float
            get() = if (totalBytes > 0L) {
                (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
    }

    data class Verifying(
        val release: AppUpdateRelease,
    ) : AppUpdateState

    data class ReadyToInstall(
        val release: AppUpdateRelease,
        val apkFile: File,
        val needsInstallPermission: Boolean,
    ) : AppUpdateState

    data class Error(
        val message: String,
        val release: AppUpdateRelease? = null,
    ) : AppUpdateState
}
