package com.zenithsky.wallpaper.wallpaper

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import com.zenithsky.wallpaper.astronomy.SkyCatalogLoader
import com.zenithsky.wallpaper.data.LocationRepository
import com.zenithsky.wallpaper.data.SkyPreferences
import com.zenithsky.wallpaper.render.SkyMapRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Real-time Live Wallpaper Service that renders the actual sky above the user's current
 * geographic location using the Hipparcos star catalog, Stellarium constellations, Milky Way,
 * and live planetary ephemeris.
 *
 * Battery-friendly: redraws once per minute while visible (sky rotates 0.25 deg/min) and
 * completely pauses updates when the screen is off or hidden.
 */
class SkyLiveWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = SkyEngine()

    inner class SkyEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val handler = Handler(Looper.getMainLooper())
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val prefs by lazy { SkyPreferences(applicationContext) }
        private val locationRepo by lazy { LocationRepository(applicationContext) }

        @Volatile
        private var renderer: SkyMapRenderer? = null

        private var visible = false
        private var surfaceWidth = 0
        private var surfaceHeight = 0
        private var lastLocationAttemptMs = 0L

        private val periodicRedraw = object : Runnable {
            override fun run() {
                if (!visible) return
                maybeRefreshLocation()
                drawFrame()
                handler.postDelayed(this, REDRAW_INTERVAL_MS)
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            prefs.registerListener(this)
            // Preload authentic astronomical catalog off the main thread
            scope.launch {
                val catalog = SkyCatalogLoader.getOrLoad(applicationContext)
                renderer = SkyMapRenderer(catalog)
                handler.post { if (visible) drawFrame() }
            }
        }

        override fun onSurfaceChanged(
            holder: SurfaceHolder,
            format: Int,
            width: Int,
            height: Int
        ) {
            super.onSurfaceChanged(holder, format, width, height)
            surfaceWidth = width
            surfaceHeight = height
            drawFrame()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            handler.removeCallbacks(periodicRedraw)
            if (visible) {
                maybeRefreshLocation()
                drawFrame()
                handler.postDelayed(periodicRedraw, REDRAW_INTERVAL_MS)
            }
        }

        override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
            if (visible) {
                handler.post { drawFrame() }
            }
        }

        override fun onDestroy() {
            handler.removeCallbacks(periodicRedraw)
            prefs.unregisterListener(this)
            scope.cancel()
            super.onDestroy()
        }

        /**
         * Re-detects location only if the user enabled a background interval in Settings and
         * granted "Allow all the time" (Android 10+). Without that, background location calls
         * return nothing, so the last fix saved while the app was open is kept instead.
         */
        private fun maybeRefreshLocation() {
            val now = System.currentTimeMillis()
            // Don't hammer the provider if a fix keeps failing: at most one attempt per redraw cycle.
            if (now - lastLocationAttemptMs < MIN_ATTEMPT_SPACING_MS) return
            val settings = prefs.load()
            if (!locationRepo.shouldRefreshInBackground(settings, now)) return

            lastLocationAttemptMs = now
            scope.launch {
                val loc = locationRepo.fetchCurrentLocation() ?: return@launch
                prefs.updateLocation(loc.latitude, loc.longitude, loc.label, isManual = false)
                handler.post { if (visible) drawFrame() }
            }
        }

        private fun drawFrame() {
            val activeRenderer = renderer ?: return
            val holder = surfaceHolder ?: return
            if (surfaceWidth <= 0 || surfaceHeight <= 0) return

            var canvas: android.graphics.Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    val settings = prefs.load()
                    activeRenderer.render(
                        canvas = canvas,
                        width = canvas.width,
                        height = canvas.height,
                        settings = settings,
                        epochMillis = System.currentTimeMillis()
                    )
                }
            } catch (_: Throwable) {
                // Surface may have been torn down during lock/unlock
            } finally {
                if (canvas != null) {
                    runCatching { holder.unlockCanvasAndPost(canvas) }
                }
            }
        }
    }

    companion object {
        private const val REDRAW_INTERVAL_MS = 60_000L // 1 minute
        private const val MIN_ATTEMPT_SPACING_MS = 5 * 60_000L // retry a failed fix no sooner than 5 min
    }
}
