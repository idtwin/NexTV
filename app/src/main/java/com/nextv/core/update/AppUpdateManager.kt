package com.nextv.core.update

import android.content.Context
import com.nextv.BuildConfig
import com.nextv.core.network.SafeNetworkError
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Lightweight preference store for update check throttling and snoozed release tags.
 */
interface UpdatePrefsStore {
    var lastCheckedEpochMillis: Long
    var skippedTag: String?
}

internal class SharedPrefsUpdatePrefsStore(
    context: Context,
) : UpdatePrefsStore {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override var lastCheckedEpochMillis: Long
        get() = prefs.getLong(KEY_LAST_CHECKED, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_CHECKED, value).apply()
        }

    override var skippedTag: String?
        get() = prefs.getString(KEY_SKIPPED_TAG, null)
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrBlank()) remove(KEY_SKIPPED_TAG) else putString(KEY_SKIPPED_TAG, value)
            }.apply()
        }

    companion object {
        private const val PREFS_NAME = "vigil_update_prefs"
        private const val KEY_LAST_CHECKED = "last_checked_epoch_ms"
        private const val KEY_SKIPPED_TAG = "skipped_tag"
    }
}

/**
 * Coordinates throttled GitHub Releases checks, streaming APK downloads with SHA-256 verification,
 * stale cache cleanup, and Android package-installer handoff.
 */
@Singleton
class AppUpdateManager internal constructor(
    private val updatesDir: File,
    val configuredRepoSlug: String,
    val currentVersionName: String,
    private val releaseClient: GitHubReleaseClient,
    private val okHttpClient: OkHttpClient,
    private val nowProvider: () -> Long,
    private val prefsStore: UpdatePrefsStore,
    private val canInstallProvider: () -> Boolean,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        releaseClient: GitHubReleaseClient,
        @Named("streamingOkHttp") okHttpClient: OkHttpClient,
    ) : this(
        updatesDir = File(context.cacheDir, UPDATES_DIR_NAME),
        configuredRepoSlug = BuildConfig.UPDATE_GITHUB_REPO.trim(),
        currentVersionName = BuildConfig.VERSION_NAME,
        releaseClient = releaseClient,
        okHttpClient = okHttpClient,
        nowProvider = System::currentTimeMillis,
        prefsStore = SharedPrefsUpdatePrefsStore(context),
        canInstallProvider = { ApkInstaller.canRequestPackageInstalls(context) },
    )

    private val _state = MutableStateFlow<AppUpdateState>(
        if (configuredRepoSlug.isBlank()) AppUpdateState.NotConfigured else AppUpdateState.Idle,
    )
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val _showPromptDialog = MutableStateFlow(false)
    val showPromptDialog: StateFlow<Boolean> = _showPromptDialog.asStateFlow()

    private var downloadJob: Job? = null
    private var lastKnownRelease: AppUpdateRelease? = null

    val isConfigured: Boolean
        get() = configuredRepoSlug.isNotBlank()

    suspend fun checkForUpdates(force: Boolean = false) {
        if (!isConfigured) {
            _state.value = AppUpdateState.NotConfigured
            return
        }

        if (downloadJob?.isActive == true) return
        if (_state.value is AppUpdateState.Checking) return

        cleanupStaleFiles()

        val now = nowProvider()
        if (!force) {
            val elapsed = now - prefsStore.lastCheckedEpochMillis
            if (prefsStore.lastCheckedEpochMillis > 0L && elapsed in 0 until CHECK_THROTTLE_MILLIS) {
                return
            }
        }

        _state.value = AppUpdateState.Checking
        if (force) {
            _showPromptDialog.value = false
        }

        try {
            val release = releaseClient.fetchLatestRelease(configuredRepoSlug)
            prefsStore.lastCheckedEpochMillis = now
            if (SemVer.isNewer(release.versionName, currentVersionName)) {
                lastKnownRelease = release
                _state.value = AppUpdateState.Available(release)
                if (force || release.tagName != prefsStore.skippedTag) {
                    _showPromptDialog.value = true
                }
            } else {
                lastKnownRelease = null
                _state.value = AppUpdateState.UpToDate(
                    currentVersion = currentVersionName,
                    checkedAtEpochMillis = now,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val message = SafeNetworkError.summarize(t)
            _state.value = AppUpdateState.Error(message = message, release = null)
        }
    }

    fun startDownload(release: AppUpdateRelease) {
        if (downloadJob?.isActive == true) return
        lastKnownRelease = release
        _showPromptDialog.value = true

        downloadJob = scope.launch {
            val safeVersion = release.versionName.replace(SAFE_FILE_REGEX, "_").ifBlank { "latest" }
            if (!updatesDir.exists()) {
                updatesDir.mkdirs()
            }
            val tmpFile = File(updatesDir, "vigil-$safeVersion.apk.tmp")
            val finalFile = File(updatesDir, "vigil-$safeVersion.apk")
            runCatching { tmpFile.delete() }

            _state.value = AppUpdateState.Downloading(
                release = release,
                bytesDownloaded = 0L,
                totalBytes = release.apkSizeBytes,
            )

            try {
                val request = Request.Builder()
                    .url(release.apkDownloadUrl)
                    .header("User-Agent", "Vigil-AndroidTV/$currentVersionName")
                    .build()

                val digest = MessageDigest.getInstance("SHA-256")
                var bytesDownloaded = 0L
                var totalBytes = release.apkSizeBytes
                var lastEmitTime = 0L

                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("APK download failed (HTTP ${response.code}).")
                    }
                    val body = response.body
                    if (body.contentLength() > 0L) {
                        totalBytes = body.contentLength()
                    }
                    body.byteStream().use { input ->
                        FileOutputStream(tmpFile).use { output ->
                            val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                bytesDownloaded += read

                                val now = nowProvider()
                                if (now - lastEmitTime >= PROGRESS_THROTTLE_MILLIS ||
                                    (totalBytes > 0L && bytesDownloaded >= totalBytes)
                                ) {
                                    lastEmitTime = now
                                    _state.value = AppUpdateState.Downloading(
                                        release = release,
                                        bytesDownloaded = bytesDownloaded,
                                        totalBytes = totalBytes,
                                    )
                                }
                            }
                        }
                    }
                }

                if (bytesDownloaded <= 0L) {
                    throw IllegalStateException("Downloaded APK file is empty.")
                }

                _state.value = AppUpdateState.Verifying(release)
                val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                val expectedSha256 = release.expectedSha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                if (expectedSha256 != null && actualSha256 != expectedSha256) {
                    runCatching { tmpFile.delete() }
                    throw IllegalStateException("Downloaded APK failed SHA-256 integrity verification.")
                }

                if (!tmpFile.renameTo(finalFile)) {
                    finalFile.delete()
                    if (!tmpFile.renameTo(finalFile)) {
                        tmpFile.copyTo(finalFile, overwrite = true)
                        tmpFile.delete()
                    }
                }

                _state.value = AppUpdateState.ReadyToInstall(
                    release = release,
                    apkFile = finalFile,
                    needsInstallPermission = !canInstallProvider(),
                )
            } catch (ce: CancellationException) {
                runCatching { tmpFile.delete() }
                throw ce
            } catch (t: Throwable) {
                runCatching { tmpFile.delete() }
                _state.value = AppUpdateState.Error(
                    message = SafeNetworkError.summarize(t),
                    release = release,
                )
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        cleanupTempFiles()
        val release = lastKnownRelease
        if (release != null) {
            _state.value = AppUpdateState.Available(release)
        } else {
            _state.value = if (isConfigured) AppUpdateState.Idle else AppUpdateState.NotConfigured
        }
    }

    fun openPromptDialog() {
        if (lastKnownRelease != null || _state.value is AppUpdateState.ReadyToInstall || _state.value is AppUpdateState.Error) {
            _showPromptDialog.value = true
        }
    }

    fun dismissPromptDialog(snoozeCurrentVersion: Boolean = false) {
        if (snoozeCurrentVersion) {
            val tag = when (val st = _state.value) {
                is AppUpdateState.Available -> st.release.tagName
                is AppUpdateState.ReadyToInstall -> st.release.tagName
                is AppUpdateState.Error -> st.release?.tagName
                else -> lastKnownRelease?.tagName
            }
            if (!tag.isNullOrBlank()) {
                prefsStore.skippedTag = tag
            }
        }
        _showPromptDialog.value = false
    }

    fun refreshInstallPermission() {
        val current = _state.value
        if (current is AppUpdateState.ReadyToInstall) {
            _state.value = current.copy(needsInstallPermission = !canInstallProvider())
        }
    }

    private fun cleanupTempFiles() {
        runCatching {
            updatesDir.listFiles()
                ?.filter { it.name.endsWith(".tmp") }
                ?.forEach { runCatching { it.delete() } }
        }
    }

    private fun cleanupStaleFiles() {
        val currentApk = (_state.value as? AppUpdateState.ReadyToInstall)?.apkFile?.absolutePath
        runCatching {
            updatesDir.listFiles()?.forEach { file ->
                if (file.absolutePath != currentApk) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    companion object {
        const val UPDATES_DIR_NAME = "updates"
        const val CHECK_THROTTLE_MILLIS = 12L * 60L * 60L * 1000L
        private const val DOWNLOAD_BUFFER_BYTES = 32 * 1024
        private const val PROGRESS_THROTTLE_MILLIS = 120L
        private val SAFE_FILE_REGEX = Regex("[^A-Za-z0-9._-]")
    }
}
