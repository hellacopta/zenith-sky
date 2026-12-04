package com.zenithsky.wallpaper.data

import android.content.Context
import android.content.SharedPreferences

enum class SkyTheme(val id: String, val label: String) {
    STELLARIUM_MIDNIGHT("stellarium_midnight", "Stellarium Midnight"),
    AMOLED_BLACK("amoled_black", "AMOLED Pure Black"),
    DEEP_ATLAS("deep_atlas", "Celestial Atlas"),
    NIGHT_VISION_RED("night_vision_red", "Night Vision Red");

    companion object {
        fun fromId(id: String?): SkyTheme = entries.find { it.id == id } ?: STELLARIUM_MIDNIGHT
    }
}

enum class AutoUpdateInterval(val minutes: Long, val label: String) {
    OFF(0L, "Off"),
    MINUTES_15(15L, "Every 15 min"),
    MINUTES_30(30L, "Every 30 min"),
    MINUTES_60(60L, "Every hour");

    companion object {
        fun fromMinutes(min: Long): AutoUpdateInterval =
            entries.find { it.minutes == min } ?: OFF
    }
}

/**
 * How often the Live Wallpaper / auto-refresh worker may re-detect location while the app is
 * not open. Needs ACCESS_BACKGROUND_LOCATION ("Allow all the time") on Android 10+.
 */
enum class BackgroundLocationInterval(val minutes: Long, val label: String) {
    OFF(0L, "Off"),
    MINUTES_30(30L, "30 min"),
    HOURS_1(60L, "1 hr"),
    HOURS_2(120L, "2 hr"),
    HOURS_6(360L, "6 hr"),
    HOURS_12(720L, "12 hr");

    companion object {
        fun fromMinutes(min: Long): BackgroundLocationInterval =
            entries.find { it.minutes == min } ?: OFF
    }
}

data class SkySettings(
    val latitude: Double = 37.7749,
    val longitude: Double = -122.4194,
    val locationLabel: String = "Tap GPS to detect location",
    val hasGpsFix: Boolean = false,
    val useManualLocation: Boolean = false,
    val theme: SkyTheme = SkyTheme.STELLARIUM_MIDNIGHT,
    /** Zenith-centered angular diameter in degrees (180 = full sky horizon dome, 120 = overhead wide view). */
    val fovDeg: Float = 155f,
    /** Azimuth rotation offset in degrees (0 = North Up, 180 = South Up). */
    val rotationDeg: Float = 0f,
    val showConstellationLines: Boolean = true,
    val showConstellationLabels: Boolean = true,
    val showStarNames: Boolean = true,
    /** Fade brightness of constellation lines between stars (0.0 = hidden, 1.0 = full brightness). */
    val constellationLineOpacity: Float = 0.65f,
    /** Fade brightness of overlays: star/constellation/planet labels, grid, horizon, ecliptic, DSOs (0.0..1.0). */
    val overlayBrightness: Float = 0.75f,
    val showMilkyWay: Boolean = true,
    val showPlanets: Boolean = true,
    val showMessier: Boolean = false,
    val showGrid: Boolean = true,
    val showEcliptic: Boolean = false,
    /** When true, keeps stars visible even during daytime. When false, simulates real daylight/twilight sky. */
    val alwaysDarkSky: Boolean = true,
    val showInfoStamp: Boolean = false,
    val limitingMagnitude: Float = 6.5f,
    val autoUpdateInterval: AutoUpdateInterval = AutoUpdateInterval.OFF,
    val backgroundLocationInterval: BackgroundLocationInterval = BackgroundLocationInterval.OFF,
    /** Epoch millis of the last location fix saved (GPS or manual), 0 if none. */
    val lastLocationFixMs: Long = 0L
)

class SkyPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): SkySettings = SkySettings(
        latitude = java.lang.Double.longBitsToDouble(
            prefs.getLong(KEY_LAT, java.lang.Double.doubleToRawLongBits(37.7749))
        ),
        longitude = java.lang.Double.longBitsToDouble(
            prefs.getLong(KEY_LON, java.lang.Double.doubleToRawLongBits(-122.4194))
        ),
        locationLabel = prefs.getString(KEY_LOC_LABEL, "Tap GPS to detect location")
            ?: "Tap GPS to detect location",
        hasGpsFix = prefs.getBoolean(KEY_HAS_FIX, false),
        useManualLocation = prefs.getBoolean(KEY_MANUAL_LOC, false),
        theme = SkyTheme.fromId(prefs.getString(KEY_THEME, null)),
        fovDeg = prefs.getFloat(KEY_FOV, 155f),
        rotationDeg = prefs.getFloat(KEY_ROTATION, 0f),
        showConstellationLines = prefs.getBoolean(KEY_CONST_LINES, true),
        showConstellationLabels = prefs.getBoolean(KEY_CONST_LABELS, true),
        showStarNames = prefs.getBoolean(KEY_STAR_NAMES, true),
        constellationLineOpacity = prefs.getFloat(KEY_CONST_LINE_OPACITY, 0.65f).coerceIn(0f, 1f),
        overlayBrightness = prefs.getFloat(KEY_OVERLAY_BRIGHTNESS, 0.75f).coerceIn(0f, 1f),
        showMilkyWay = prefs.getBoolean(KEY_MILKY_WAY, true),
        showPlanets = prefs.getBoolean(KEY_PLANETS, true),
        showMessier = prefs.getBoolean(KEY_MESSIER, false),
        showGrid = prefs.getBoolean(KEY_GRID, true),
        showEcliptic = prefs.getBoolean(KEY_ECLIPTIC, false),
        alwaysDarkSky = prefs.getBoolean(KEY_ALWAYS_DARK, true),
        showInfoStamp = prefs.getBoolean(KEY_INFO_STAMP, false),
        limitingMagnitude = prefs.getFloat(KEY_LIMIT_MAG, 6.5f),
        autoUpdateInterval = AutoUpdateInterval.fromMinutes(prefs.getLong(KEY_AUTO_UPDATE, 0L)),
        backgroundLocationInterval = BackgroundLocationInterval.fromMinutes(prefs.getLong(KEY_BG_LOCATION, 0L)),
        lastLocationFixMs = prefs.getLong(KEY_LAST_FIX_MS, 0L)
    )

    fun save(settings: SkySettings) {
        prefs.edit()
            .putLong(KEY_LAT, java.lang.Double.doubleToRawLongBits(settings.latitude))
            .putLong(KEY_LON, java.lang.Double.doubleToRawLongBits(settings.longitude))
            .putString(KEY_LOC_LABEL, settings.locationLabel)
            .putBoolean(KEY_HAS_FIX, settings.hasGpsFix)
            .putBoolean(KEY_MANUAL_LOC, settings.useManualLocation)
            .putString(KEY_THEME, settings.theme.id)
            .putFloat(KEY_FOV, settings.fovDeg)
            .putFloat(KEY_ROTATION, settings.rotationDeg)
            .putBoolean(KEY_CONST_LINES, settings.showConstellationLines)
            .putBoolean(KEY_CONST_LABELS, settings.showConstellationLabels)
            .putBoolean(KEY_STAR_NAMES, settings.showStarNames)
            .putFloat(KEY_CONST_LINE_OPACITY, settings.constellationLineOpacity.coerceIn(0f, 1f))
            .putFloat(KEY_OVERLAY_BRIGHTNESS, settings.overlayBrightness.coerceIn(0f, 1f))
            .putBoolean(KEY_MILKY_WAY, settings.showMilkyWay)
            .putBoolean(KEY_PLANETS, settings.showPlanets)
            .putBoolean(KEY_MESSIER, settings.showMessier)
            .putBoolean(KEY_GRID, settings.showGrid)
            .putBoolean(KEY_ECLIPTIC, settings.showEcliptic)
            .putBoolean(KEY_ALWAYS_DARK, settings.alwaysDarkSky)
            .putBoolean(KEY_INFO_STAMP, settings.showInfoStamp)
            .putFloat(KEY_LIMIT_MAG, settings.limitingMagnitude)
            .putLong(KEY_AUTO_UPDATE, settings.autoUpdateInterval.minutes)
            .putLong(KEY_BG_LOCATION, settings.backgroundLocationInterval.minutes)
            .putLong(KEY_LAST_FIX_MS, settings.lastLocationFixMs)
            .apply()
    }

    fun updateLocation(lat: Double, lon: Double, label: String, isManual: Boolean = false) {
        val current = load()
        save(
            current.copy(
                latitude = lat,
                longitude = lon,
                locationLabel = label,
                hasGpsFix = true,
                useManualLocation = isManual,
                lastLocationFixMs = System.currentTimeMillis()
            )
        )
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        private const val PREFS_NAME = "zenith_sky_prefs"
        private const val KEY_LAT = "lat"
        private const val KEY_LON = "lon"
        private const val KEY_LOC_LABEL = "loc_label"
        private const val KEY_HAS_FIX = "has_fix"
        private const val KEY_MANUAL_LOC = "manual_loc"
        private const val KEY_THEME = "theme"
        private const val KEY_FOV = "fov_deg"
        private const val KEY_ROTATION = "rotation_deg"
        private const val KEY_CONST_LINES = "const_lines"
        private const val KEY_CONST_LABELS = "const_labels"
        private const val KEY_STAR_NAMES = "star_names"
        private const val KEY_CONST_LINE_OPACITY = "const_line_opacity"
        private const val KEY_OVERLAY_BRIGHTNESS = "overlay_brightness"
        private const val KEY_MILKY_WAY = "milky_way"
        private const val KEY_PLANETS = "planets"
        private const val KEY_MESSIER = "messier"
        private const val KEY_GRID = "grid"
        private const val KEY_ECLIPTIC = "ecliptic"
        private const val KEY_ALWAYS_DARK = "always_dark"
        private const val KEY_INFO_STAMP = "info_stamp"
        private const val KEY_LIMIT_MAG = "limit_mag"
        private const val KEY_AUTO_UPDATE = "auto_update_min"
        private const val KEY_BG_LOCATION = "bg_location_min"
        private const val KEY_LAST_FIX_MS = "last_fix_ms"
    }
}
