package com.zenithsky.wallpaper

import android.Manifest
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.zenithsky.wallpaper.astronomy.SkyCatalog
import com.zenithsky.wallpaper.astronomy.SkyCatalogLoader
import com.zenithsky.wallpaper.data.LocationRepository
import com.zenithsky.wallpaper.data.SkyPreferences
import com.zenithsky.wallpaper.ui.SkyPreviewScreen
import com.zenithsky.wallpaper.wallpaper.SkyLiveWallpaperService
import com.zenithsky.wallpaper.wallpaper.WallpaperTarget
import com.zenithsky.wallpaper.wallpaper.WallpaperUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ZenithDarkColors = darkColorScheme(
    primary = Color(0xFF7EB2FF),
    onPrimary = Color(0xFF04152E),
    primaryContainer = Color(0xFF1A3561),
    onPrimaryContainer = Color(0xFFD7E6FF),
    secondary = Color(0xFFA2C4F5),
    onSecondary = Color(0xFF0A1B33),
    surface = Color(0xFF0B1120),
    onSurface = Color(0xFFE6EEFF),
    surfaceVariant = Color(0xFF152038),
    onSurfaceVariant = Color(0xFFA7B8D6),
    background = Color(0xFF050814),
    onBackground = Color(0xFFE6EEFF)
)

class MainActivity : ComponentActivity() {

    /** Refreshed in onResume so the settings sheet reflects a grant made on the system page. */
    private val hasBackgroundLocation = mutableStateOf(false)
    private lateinit var locationRepo: LocationRepository

    override fun onResume() {
        super.onResume()
        hasBackgroundLocation.value = locationRepo.hasBackgroundLocationPermission()
    }

    /**
     * Android 10 shows an "Allow all the time" choice in the normal dialog; Android 11+ refuses the
     * dialog and expects the app to send the user to the system permission page instead. If the
     * user already said no twice the dialog is suppressed, so fall back to the app settings page.
     */
    private fun requestBackgroundLocation(launcher: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (!locationRepo.hasLocationPermission()) {
            Toast.makeText(this, "Grant location to the app first (tap the GPS button).", Toast.LENGTH_LONG).show()
            return
        }
        val canAsk = Build.VERSION.SDK_INT == Build.VERSION_CODES.Q ||
            shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        if (canAsk) {
            launcher(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else {
            openAppPermissionSettings()
        }
    }

    private fun openAppPermissionSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        if (runCatching { startActivity(intent) }.isFailure) {
            Toast.makeText(this, "Open Settings > Apps > Zenith Sky > Permissions > Location and choose \u201cAllow all the time\u201d.", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(this, "Choose Location > \u201cAllow all the time\u201d", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefs = SkyPreferences(this)
        locationRepo = LocationRepository(this)
        hasBackgroundLocation.value = locationRepo.hasBackgroundLocationPermission()

        setContent {
            MaterialTheme(colorScheme = ZenithDarkColors) {
                val scope = rememberCoroutineScope()
                var catalog by remember { mutableStateOf<SkyCatalog?>(null) }
                var settings by remember { mutableStateOf(prefs.load()) }
                var isLocating by remember { mutableStateOf(false) }
                var isApplyingWallpaper by remember { mutableStateOf(false) }
                var currentTimeMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

                fun updateSettings(newSettings: com.zenithsky.wallpaper.data.SkySettings) {
                    settings = newSettings
                    prefs.save(newSettings)
                }

                fun detectGpsLocation() {
                    scope.launch {
                        isLocating = true
                        val loc = locationRepo.fetchCurrentLocation()
                        if (loc != null) {
                            val updated = settings.copy(
                                latitude = loc.latitude,
                                longitude = loc.longitude,
                                locationLabel = loc.label,
                                hasGpsFix = true,
                                useManualLocation = false
                            )
                            updateSettings(updated)
                        } else {
                            Toast.makeText(
                                this@MainActivity,
                                "Unable to get GPS fix yet. Check location settings or pick a city manually.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        isLocating = false
                    }
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                        grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
                    if (granted) {
                        detectGpsLocation()
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "Location permission denied. You can still set coordinates manually.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }

                val backgroundPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasBackgroundLocation.value = locationRepo.hasBackgroundLocationPermission()
                    if (!granted) {
                        // Android 11+ lands here immediately without a dialog: send them to the page.
                        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) openAppPermissionSettings()
                    }
                }

                // Load authentic star catalog off the main thread
                LaunchedEffect(Unit) {
                    catalog = withContext(Dispatchers.Default) {
                        SkyCatalogLoader.getOrLoad(applicationContext)
                    }
                }

                // Automatically request or refresh GPS on startup unless user pinned a manual city
                LaunchedEffect(Unit) {
                    if (!settings.useManualLocation) {
                        if (locationRepo.hasLocationPermission()) {
                            detectGpsLocation()
                        } else {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    }
                }

                // Keep live sky clock ticking smoothly every 15 seconds while app is open
                LaunchedEffect(Unit) {
                    while (true) {
                        delay(15_000L)
                        currentTimeMs = System.currentTimeMillis()
                    }
                }

                SkyPreviewScreen(
                    catalog = catalog,
                    settings = settings,
                    currentTimeMs = currentTimeMs,
                    isLocating = isLocating,
                    isApplyingWallpaper = isApplyingWallpaper,
                    onSettingsChange = { updated ->
                        val prevInterval = settings.autoUpdateInterval
                        updateSettings(updated)
                        if (updated.autoUpdateInterval != prevInterval) {
                            WallpaperUpdater.schedulePeriodicUpdate(
                                this@MainActivity,
                                updated.autoUpdateInterval
                            )
                        }
                    },
                    onRequestGps = {
                        if (locationRepo.hasLocationPermission()) {
                            detectGpsLocation()
                        } else {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    onSetLiveWallpaper = {
                        launchLiveWallpaperPicker()
                    },
                    onApplyStaticWallpaper = { target, previewEpochMs ->
                        scope.launch {
                            isApplyingWallpaper = true
                            val result = WallpaperUpdater.applyStaticWallpaper(
                                context = this@MainActivity,
                                settings = settings,
                                target = target,
                                epochMillis = previewEpochMs
                            )
                            isApplyingWallpaper = false
                            if (result.isSuccess) {
                                Toast.makeText(
                                    this@MainActivity,
                                    "Applied real sky map to ${target.label}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                Toast.makeText(
                                    this@MainActivity,
                                    "Failed to set wallpaper: ${result.exceptionOrNull()?.localizedMessage}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    onOpenStellariumWeb = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://stellarium-web.org/"))
                        runCatching { startActivity(intent) }
                    },
                    hasBackgroundLocation = hasBackgroundLocation.value,
                    onRequestBackgroundLocation = {
                        requestBackgroundLocation { perm -> backgroundPermissionLauncher.launch(perm) }
                    }
                )
            }
        }
    }

    private fun launchLiveWallpaperPicker() {
        val directIntent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                ComponentName(this@MainActivity, SkyLiveWallpaperService::class.java)
            )
        }
        val launched = runCatching { startActivity(directIntent) }.isSuccess
        if (!launched) {
            val fallback = Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)
            val fallbackOk = runCatching { startActivity(fallback) }.isSuccess
            if (!fallbackOk) {
                Toast.makeText(
                    this,
                    "Live Wallpaper picker is unavailable on this device. Use 'Apply Now' to set the wallpaper directly.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}
