package com.zenithsky.wallpaper.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.zenithsky.wallpaper.astronomy.SkyCatalogLoader
import com.zenithsky.wallpaper.data.AutoUpdateInterval
import com.zenithsky.wallpaper.data.LocationRepository
import com.zenithsky.wallpaper.data.SkyPreferences
import com.zenithsky.wallpaper.data.SkySettings
import com.zenithsky.wallpaper.render.SkyMapRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

enum class WallpaperTarget(val label: String, val flag: Int) {
    BOTH("Home & Lock Screen", WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK),
    HOME("Home Screen", WallpaperManager.FLAG_SYSTEM),
    LOCK("Lock Screen", WallpaperManager.FLAG_LOCK)
}

object WallpaperUpdater {
    private const val PERIODIC_WORK_NAME = "zenith_sky_auto_wallpaper"

    /**
     * Renders the real current overhead star map at the device's crisp native screen resolution
     * and applies it as the Android wallpaper via [WallpaperManager].
     */
    suspend fun applyStaticWallpaper(
        context: Context,
        settings: SkySettings,
        target: WallpaperTarget = WallpaperTarget.BOTH,
        epochMillis: Long = System.currentTimeMillis()
    ): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            val appCtx = context.applicationContext
            val metrics = appCtx.resources.displayMetrics
            val width = metrics.widthPixels.coerceIn(720, 2160)
            val height = metrics.heightPixels.coerceIn(1280, 3840)

            val catalog = SkyCatalogLoader.getOrLoad(appCtx)
            val renderer = SkyMapRenderer(catalog)

            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                renderer.render(canvas, width, height, settings, epochMillis)

                val wm = WallpaperManager.getInstance(appCtx)
                wm.setBitmap(bitmap, null, true, target.flag)
                Unit
            } finally {
                bitmap.recycle()
            }
        }
    }

    /**
     * Schedules or cancels periodic background updates of the static sky wallpaper using WorkManager.
     */
    fun schedulePeriodicUpdate(context: Context, interval: AutoUpdateInterval) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (interval == AutoUpdateInterval.OFF) {
            wm.cancelUniqueWork(PERIODIC_WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<SkyWallpaperWorker>(
            interval.minutes, TimeUnit.MINUTES
        ).build()

        wm.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }
}

class SkyWallpaperWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = SkyPreferences(applicationContext)
        var settings = prefs.load()

        // Background location only when the user opted in (interval + "Allow all the time").
        val locRepo = LocationRepository(applicationContext)
        if (locRepo.shouldRefreshInBackground(settings)) {
            val fresh = locRepo.fetchCurrentLocation()
            if (fresh != null) {
                prefs.updateLocation(fresh.latitude, fresh.longitude, fresh.label, isManual = false)
                settings = prefs.load()
            }
        }

        val applied = WallpaperUpdater.applyStaticWallpaper(
            context = applicationContext,
            settings = settings,
            target = WallpaperTarget.BOTH
        )
        return if (applied.isSuccess) Result.success() else Result.retry()
    }
}
