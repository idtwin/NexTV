package com.nextv

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowRgb565
import coil3.request.crossfade
import com.nextv.data.cache.StartupWarmupCoordinator
import com.nextv.data.metadata.TmdbBaseUrlProvider
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

/**
 * Root application class configuring Hilt dependency injection and bounded Coil 3 TV caching.
 */
@HiltAndroidApp
class NexTVApplication : Application(), SingletonImageLoader.Factory {

    @Inject
    lateinit var startupWarmupCoordinator: StartupWarmupCoordinator

    private val coldProcessLaunch = AtomicBoolean(true)

    fun consumeColdProcessLaunch(): Boolean = coldProcessLaunch.compareAndSet(true, false)

    override fun onCreate() {
        super.onCreate()
        TmdbBaseUrlProvider.configureForDebug(filesDir)
        startupWarmupCoordinator.preloadDiskSnapshotsAsync()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory())
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, MAX_MEMORY_CACHE_PERCENT)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve(DISK_CACHE_DIR))
                    .maxSizeBytes(MAX_DISK_CACHE_BYTES)
                    .build()
            }
            .allowRgb565(false)
            .crossfade(true)
            .build()

    private companion object {
        const val MAX_MEMORY_CACHE_PERCENT = 0.20
        const val MAX_DISK_CACHE_BYTES = 150L * 1024L * 1024L
        const val DISK_CACHE_DIR = "nextv_image_cache"
    }
}
