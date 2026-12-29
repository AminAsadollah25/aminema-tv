package com.amin.tvos

import android.app.Application
import coil.imageLoader
import com.amin.tvos.data.CatalogRepository
import com.amin.tvos.data.LiveChannelHealthCoordinator
import com.amin.tvos.data.LibraryRepository
import com.amin.tvos.data.ServicesRepository
import com.amin.tvos.data.SettingsRepository
import com.amin.tvos.update.UpdateRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Application + lightweight service locator.
 * Kept dependency-injection-framework-free for fast startup on Android boxes.
 */
class AminTvApp : Application(), coil.ImageLoaderFactory {
    private val cacheMaintenanceStarted = AtomicBoolean(false)

    /** Lazy Coil factory: no image client or Chromium work is added to app startup. */
    override fun newImageLoader(): coil.ImageLoader {
        val lowRam = (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice
        return coil.ImageLoader.Builder(this)
            .memoryCache {
                coil.memory.MemoryCache.Builder(this).maxSizePercent(if(lowRam) 0.10 else 0.15).build()
            }
            // Same directory as Coil's default cache: keep useful warm entries.
            .diskCache {
                coil.disk.DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes((if (lowRam) 32L else 48L) * 1024 * 1024)
                    .build()
            }
            .bitmapFactoryMaxParallelism(if(lowRam) 1 else 2)
            .okHttpClient {
                okhttp3.OkHttpClient.Builder().dispatcher(okhttp3.Dispatcher().apply {
                    // Still below what an ordinary browser opens per site.
                    maxRequests = if (lowRam) 4 else 8
                    maxRequestsPerHost = if (lowRam) 2 else 4
                }).build()
            }
            .build()
    }

    /** Called after Home's first frame; neither task touches WebView or persistent app data. */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    internal suspend fun maintainDisposableCaches(): Unit = withContext(Dispatchers.IO) {
        if (!cacheMaintenanceStarted.compareAndSet(false, true)) return@withContext
        runCatching { updateRepository.pruneSupersededDownloads() }
        runCatching {
            // In Coil 2.7 an existing oversized journal is only trimmed after a write.
            // A reserved empty edit followed by abort schedules its normal LRU cleanup
            // without a network request, cache reset, or any persistent dummy entry.
            val disk = imageLoader.diskCache ?: return@runCatching
            if (disk.size > disk.maxSize) disk.openEditor("aminema:disk-budget-maintenance")?.abort()
        }
    }

    val servicesRepository by lazy { ServicesRepository(this) }
    val libraryRepository by lazy { LibraryRepository(this) }
    val catalogRepository by lazy { CatalogRepository(this) }
    val settingsRepository by lazy { SettingsRepository(this) }
    val updateRepository by lazy { UpdateRepository(this) }
    val newEpisodesRepository by lazy { com.amin.tvos.data.NewEpisodesRepository(this) }
    val shelfRepository by lazy { com.amin.tvos.data.ShelfRepository(this) }
    /** Short saves that must finish after their screen has closed. */
    val backgroundScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Default)
    val journeyLookupRepository by lazy { com.amin.tvos.data.JourneyLookupRepository(this) }
    val marathonDiscoveryRepository by lazy { com.amin.tvos.data.MarathonDiscoveryRepository(this) }
    val liveChannelHealthCoordinator by lazy { LiveChannelHealthCoordinator(this) }

    override fun onCreate() {
        super.onCreate()
        // Do not initialise Chromium before the first native frame. Every provider
        // WebView enables cookies before navigation; existing persistent cookies stay intact.
    }

}
