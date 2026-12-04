package com.zenithsky.wallpaper.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import android.os.Build
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zenithsky.wallpaper.astronomy.SkyCatalog
import com.zenithsky.wallpaper.data.AutoUpdateInterval
import com.zenithsky.wallpaper.data.BackgroundLocationInterval
import com.zenithsky.wallpaper.data.LocationRepository
import com.zenithsky.wallpaper.data.SkySettings
import com.zenithsky.wallpaper.data.SkyTheme
import com.zenithsky.wallpaper.render.SkyMapRenderer
import com.zenithsky.wallpaper.render.SkyRenderTelemetry
import com.zenithsky.wallpaper.wallpaper.WallpaperTarget
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class PresetCity(val name: String, val lat: Double, val lon: Double)

private enum class WallpaperPreviewMode(val label: String) {
    LOCK_SCREEN("Lock Screen"),
    HOME_SCREEN("Home Screen"),
    CLEAN_SKY("Clean Sky")
}

private val PRESET_CITIES = listOf(
    PresetCity("San Francisco, US", 37.7749, -122.4194),
    PresetCity("New York, US", 40.7128, -74.0060),
    PresetCity("London, UK", 51.5074, -0.1278),
    PresetCity("Tokyo, JP", 35.6762, 139.6503),
    PresetCity("Sydney, AU", -33.8688, 151.2093),
    PresetCity("Reykjavik, IS", 64.1466, -21.9426),
    PresetCity("Atacama, CL", -23.0234, -67.7538),
    PresetCity("Mauna Kea, HI", 19.8207, -155.4681)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkyPreviewScreen(
    catalog: SkyCatalog?,
    settings: SkySettings,
    currentTimeMs: Long,
    isLocating: Boolean,
    isApplyingWallpaper: Boolean,
    onSettingsChange: (SkySettings) -> Unit,
    onRequestGps: () -> Unit,
    onSetLiveWallpaper: () -> Unit,
    onApplyStaticWallpaper: (WallpaperTarget, Long) -> Unit,
    onOpenStellariumWeb: () -> Unit,
    hasBackgroundLocation: Boolean = false,
    onRequestBackgroundLocation: () -> Unit = {}
) {
    val renderer = remember(catalog) { catalog?.let { SkyMapRenderer(it) } }
    var telemetry by remember { mutableStateOf<SkyRenderTelemetry?>(null) }
    var showCustomizeSheet by remember { mutableStateOf(false) }
    var showApplyTargetDialog by remember { mutableStateOf(false) }
    var showLocationDialog by remember { mutableStateOf(false) }
    var showTimeSlider by remember { mutableStateOf(false) }
    var showQuickFadePanel by remember { mutableStateOf(false) }
    var isWallpaperPreviewMode by remember { mutableStateOf(false) }
    var previewMode by remember { mutableStateOf(WallpaperPreviewMode.LOCK_SCREEN) }
    var showPreviewAdjustPanel by remember { mutableStateOf(false) }
    var timeOffsetHours by remember { mutableFloatStateOf(0f) }

    val previewEpochMs = currentTimeMs + (timeOffsetHours * 3_600_000L).toLong()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF040712))
    ) {
        // 1. Full-Bleed Real-Time Astronomical Sky Canvas
        if (renderer != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawIntoCanvas { composeCanvas ->
                    val stats = renderer.render(
                        canvas = composeCanvas.nativeCanvas,
                        width = size.width.toInt(),
                        height = size.height.toInt(),
                        settings = settings,
                        epochMillis = previewEpochMs
                    )
                    if (telemetry?.lstFormatted != stats.lstFormatted ||
                        telemetry?.visibleStarCount != stats.visibleStarCount ||
                        telemetry?.moonIlluminationPct != stats.moonIlluminationPct
                    ) {
                        telemetry = stats
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(color = Color(0xFF7EB2FF))
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Loading Hipparcos & Stellarium Catalog...",
                    color = Color(0xFFB7CEF5),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // 2A. Wallpaper Preview Mode (realistic Lock Screen / Home Screen / Clean Sky mockup)
        if (isWallpaperPreviewMode) {
            WallpaperMockupOverlay(
                mode = previewMode,
                epochMs = previewEpochMs,
                settings = settings,
                showAdjustPanel = showPreviewAdjustPanel,
                onModeChange = { previewMode = it },
                onToggleAdjustPanel = { showPreviewAdjustPanel = !showPreviewAdjustPanel },
                onSettingsChange = onSettingsChange,
                onExitPreview = {
                    isWallpaperPreviewMode = false
                    showPreviewAdjustPanel = false
                }
            )
        } else {
            // 2B. Standard Companion Controls
            // Subtle top & bottom gradient scrims for legible glass controls
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xB8040814), Color.Transparent)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0xDE040814))
                        )
                    )
            )

            // Top Floating Telemetry & Location Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .align(Alignment.TopCenter)
            ) {
                Surface(
                    color = Color(0xB80D162B),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0x387EB2FF), RoundedCornerShape(20.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .clickable { showLocationDialog = true }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Explore,
                            contentDescription = null,
                            tint = Color(0xFF7EB2FF),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = settings.locationLabel,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = LocationRepository.formatCoords(settings.latitude, settings.longitude) +
                                    (if (settings.useManualLocation) " · Manual" else " · Live GPS"),
                                color = Color(0xFFA7BFE8),
                                fontSize = 11.sp
                            )
                        }
                        IconButton(
                            onClick = onRequestGps,
                            enabled = !isLocating,
                            modifier = Modifier.size(36.dp)
                        ) {
                            if (isLocating) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = Color(0xFF7EB2FF),
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.MyLocation,
                                    contentDescription = "Detect GPS location",
                                    tint = Color(0xFF9AC5FF)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Real Astronomical Telemetry Strip
                telemetry?.let { t ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryPill("LST ${t.lstFormatted}")
                        TelemetryPill("${t.visibleStarCount} real stars")
                        TelemetryPill("Moon ${t.moonIlluminationPct}% · ${t.moonPhaseName}")
                        TelemetryPill(t.twilightStatus)
                        if (t.visiblePlanets.isNotEmpty()) {
                            TelemetryPill("Planets: ${t.visiblePlanets.joinToString(", ")}")
                        }
                    }
                }
            }

            // Bottom Action Dock + Expandable Quick Fade/Labels Panel or Time Preview Slider
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .align(Alignment.BottomCenter)
            ) {
                AnimatedVisibility(
                    visible = showQuickFadePanel,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Column {
                        QuickLabelsAndFadeCard(
                            settings = settings,
                            onSettingsChange = onSettingsChange
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                }

                AnimatedVisibility(
                    visible = showTimeSlider,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Column {
                        Surface(
                            color = Color(0xCC0D162B),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, Color(0x337EB2FF), RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                val timeFmt = remember { SimpleDateFormat("EEE HH:mm", Locale.getDefault()) }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val offsetText = when {
                                        kotlin.math.abs(timeOffsetHours) < 0.05f -> "Live Real Time"
                                        timeOffsetHours > 0 -> String.format(Locale.US, "+%.1fh", timeOffsetHours)
                                        else -> String.format(Locale.US, "%.1fh", timeOffsetHours)
                                    }
                                    Text(
                                        text = "Sky Time: ${timeFmt.format(Date(previewEpochMs))} ($offsetText)",
                                        color = Color(0xFFD8E8FF),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    TextButton(
                                        onClick = { timeOffsetHours = 0f },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Text("Reset Now", fontSize = 12.sp)
                                    }
                                }
                                Slider(
                                    value = timeOffsetHours,
                                    onValueChange = { timeOffsetHours = it },
                                    valueRange = -12f..12f
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }

                // Quick utility chips above main buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SmallGlassChip(
                            label = "Preview",
                            icon = Icons.Rounded.PhoneAndroid,
                            active = false,
                            onClick = {
                                showQuickFadePanel = false
                                showTimeSlider = false
                                isWallpaperPreviewMode = true
                            }
                        )
                        SmallGlassChip(
                            label = "Fade & Labels",
                            icon = Icons.Rounded.Opacity,
                            active = showQuickFadePanel,
                            onClick = {
                                showQuickFadePanel = !showQuickFadePanel
                                if (showQuickFadePanel) showTimeSlider = false
                            }
                        )
                        SmallGlassChip(
                            label = "Time",
                            icon = Icons.Rounded.Schedule,
                            active = showTimeSlider,
                            onClick = {
                                showTimeSlider = !showTimeSlider
                                if (showTimeSlider) showQuickFadePanel = false
                            }
                        )
                        SmallGlassChip(
                            label = "Stellarium",
                            icon = Icons.AutoMirrored.Rounded.OpenInNew,
                            active = false,
                            onClick = onOpenStellariumWeb
                        )
                    }
                    Surface(
                        color = Color(0xCC142240),
                        shape = CircleShape,
                        modifier = Modifier
                            .size(42.dp)
                            .border(1.dp, Color(0x447EB2FF), CircleShape)
                            .clickable { showCustomizeSheet = true }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "All sky settings",
                                tint = Color(0xFFD8E8FF),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Primary Wallpaper Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onSetLiveWallpaper,
                        modifier = Modifier
                            .weight(1.25f)
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF3E7BFA),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Live Wallpaper", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }

                    OutlinedButton(
                        onClick = { showApplyTargetDialog = true },
                        enabled = !isApplyingWallpaper && catalog != null,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0xAA0E182E),
                            contentColor = Color(0xFFE0ECFF)
                        )
                    ) {
                        if (isApplyingWallpaper) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = Color(0xFF7EB2FF),
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Wallpaper,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Apply Now", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }

    // --- Customize Sky Bottom Sheet ---
    if (showCustomizeSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCustomizeSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            // Translucent so the live sky stays visible behind the controls and every toggle's
            // effect can be seen while adjusting it. No scrim for the same reason.
            containerColor = Color(0x8A0A1020),
            contentColor = Color(0xFFE6EEFF),
            scrimColor = Color.Transparent
        ) {
            CustomizeSkySheetContent(
                settings = settings,
                onSettingsChange = onSettingsChange,
                hasBackgroundLocation = hasBackgroundLocation,
                onRequestBackgroundLocation = onRequestBackgroundLocation
            )
        }
    }

    // --- Static Wallpaper Target Picker Dialog ---
    if (showApplyTargetDialog) {
        AlertDialog(
            onDismissRequest = { showApplyTargetDialog = false },
            containerColor = Color(0xFF0E172B),
            title = { Text("Apply Real Sky Wallpaper", color = Color.White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Renders the exact stars and planets currently above ${settings.locationLabel} at native screen resolution.",
                        color = Color(0xFFAEC3E8),
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    WallpaperTarget.entries.forEach { target ->
                        Button(
                            onClick = {
                                showApplyTargetDialog = false
                                onApplyStaticWallpaper(target, previewEpochMs)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF1A2D54),
                                contentColor = Color.White
                            )
                        ) {
                            Text(target.label)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showApplyTargetDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // --- Location Picker Dialog (GPS or Manual Coordinates / Preset Cities) ---
    if (showLocationDialog) {
        LocationPickerDialog(
            settings = settings,
            onDismiss = { showLocationDialog = false },
            onUseLiveGps = {
                showLocationDialog = false
                onSettingsChange(settings.copy(useManualLocation = false))
                onRequestGps()
            },
            onSelectManual = { lat, lon, label ->
                showLocationDialog = false
                onSettingsChange(
                    settings.copy(
                        latitude = lat,
                        longitude = lon,
                        locationLabel = label,
                        hasGpsFix = true,
                        useManualLocation = true
                    )
                )
            }
        )
    }
}

/**
 * Compact floating glass card with quick toggles for Star Names, Constellation Names,
 * and Constellation Lines, plus live brightness sliders for Lines and Overlays.
 */
@Composable
private fun QuickLabelsAndFadeCard(
    settings: SkySettings,
    onSettingsChange: (SkySettings) -> Unit
) {
    Surface(
        color = Color(0xD10B1326),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0x3D7EB2FF), RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TogglePillChip(
                    label = "Star Names",
                    selected = settings.showStarNames,
                    onClick = { onSettingsChange(settings.copy(showStarNames = !settings.showStarNames)) },
                    modifier = Modifier.weight(1f)
                )
                TogglePillChip(
                    label = "Constellations",
                    selected = settings.showConstellationLabels,
                    onClick = {
                        onSettingsChange(
                            settings.copy(showConstellationLabels = !settings.showConstellationLabels)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
                TogglePillChip(
                    label = "Star Lines",
                    selected = settings.showConstellationLines,
                    onClick = {
                        onSettingsChange(
                            settings.copy(showConstellationLines = !settings.showConstellationLines)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(10.dp))

            BrightnessSliderRow(
                title = "Lines Between Stars",
                value = settings.constellationLineOpacity,
                enabled = settings.showConstellationLines,
                onValueChange = { onSettingsChange(settings.copy(constellationLineOpacity = it)) }
            )

            BrightnessSliderRow(
                title = "Overlays & Labels",
                value = settings.overlayBrightness,
                enabled = true,
                onValueChange = { onSettingsChange(settings.copy(overlayBrightness = it)) }
            )
        }
    }
}

@Composable
private fun TogglePillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) Color(0xFF234B8F) else Color(0x99101A30)
    val border = if (selected) Color(0xAA7EB2FF) else Color(0x337EB2FF)
    val textCol = if (selected) Color.White else Color(0xFF93ACCF)
    Surface(
        color = bg,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
        ) {
            Text(
                text = label,
                color = textCol,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BrightnessSliderRow(
    title: String,
    value: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = if (enabled) Color(0xFFD8E8FF) else Color(0xFF667B9E),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${(value * 100f).toInt()}%",
                color = if (enabled) Color(0xFF9EC5FF) else Color(0xFF667B9E),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            valueRange = 0f..1f,
            modifier = Modifier.height(34.dp)
        )
    }
}

/**
 * Full-screen Wallpaper Preview overlay allowing users to see exactly how the live sky map
 * looks behind an Android Lock Screen clock, Home Screen app grid, or completely unobstructed,
 * while adjusting label toggles and brightness sliders live.
 */
@Composable
private fun WallpaperMockupOverlay(
    mode: WallpaperPreviewMode,
    epochMs: Long,
    settings: SkySettings,
    showAdjustPanel: Boolean,
    onModeChange: (WallpaperPreviewMode) -> Unit,
    onToggleAdjustPanel: () -> Unit,
    onSettingsChange: (SkySettings) -> Unit,
    onExitPreview: () -> Unit
) {
    val clockFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFmt = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }
    val nowDate = Date(epochMs)

    Box(modifier = Modifier.fillMaxSize()) {
        // Mockup Content Layer (Lock Screen or Home Screen)
        when (mode) {
            WallpaperPreviewMode.LOCK_SCREEN -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(top = 84.dp, bottom = 104.dp, start = 24.dp, end = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = Color(0xCCFFFFFF),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = clockFmt.format(nowDate),
                        color = Color(0xF2FFFFFF),
                        fontSize = 72.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = (-2).sp
                    )
                    Text(
                        text = dateFmt.format(nowDate),
                        color = Color(0xD9E6EEFF),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.weight(1f))
                    // Subtle lock screen quick action circles
                    if (!showAdjustPanel) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                color = Color(0x55000000),
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(46.dp)
                                    .border(1.dp, Color(0x33FFFFFF), CircleShape)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.FlashlightOn,
                                        contentDescription = null,
                                        tint = Color(0xDDFFFFFF),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Surface(
                                color = Color(0x55000000),
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(46.dp)
                                    .border(1.dp, Color(0x33FFFFFF), CircleShape)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.CameraAlt,
                                        contentDescription = null,
                                        tint = Color(0xDDFFFFFF),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            WallpaperPreviewMode.HOME_SCREEN -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(top = 82.dp, bottom = 104.dp, start = 24.dp, end = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Minimal At-a-Glance widget mockup
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = dateFmt.format(nowDate),
                            color = Color(0xF0FFFFFF),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${settings.locationLabel} · Clear Sky",
                            color = Color(0xCCD4E4FF),
                            fontSize = 13.sp
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    if (!showAdjustPanel) {
                        // Subtle translucent home icon row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            listOf("Calendar", "Photos", "Maps", "Clock").forEach { name ->
                                MockAppIcon(name)
                            }
                        }
                        Spacer(Modifier.height(22.dp))
                        // Search bar pill mockup
                        Surface(
                            color = Color(0x66121A2E),
                            shape = RoundedCornerShape(28.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(28.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = Color(0xCCFFFFFF),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("Search apps & web", color = Color(0xAAFFFFFF), fontSize = 14.sp)
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        // Bottom 4-icon dock mockup
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            repeat(4) {
                                Surface(
                                    color = Color(0x55FFFFFF),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .size(50.dp)
                                        .border(1.dp, Color(0x44FFFFFF), CircleShape)
                                ) {}
                            }
                        }
                    }
                }
            }

            WallpaperPreviewMode.CLEAN_SKY -> {
                // Intentionally unobstructed full-bleed sky map!
            }
        }

        // Top Floating Preview Mode Switcher + Close Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                color = Color(0xB80A1122),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.border(1.dp, Color(0x387EB2FF), RoundedCornerShape(22.dp))
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WallpaperPreviewMode.entries.forEach { m ->
                        val active = m == mode
                        Surface(
                            color = if (active) Color(0xFF2B59B0) else Color.Transparent,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onModeChange(m) }
                        ) {
                            Text(
                                text = m.label,
                                color = if (active) Color.White else Color(0xFFAEC4E8),
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            Surface(
                color = Color(0xB80A1122),
                shape = CircleShape,
                modifier = Modifier
                    .size(38.dp)
                    .border(1.dp, Color(0x387EB2FF), CircleShape)
                    .clickable(onClick = onExitPreview)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Exit wallpaper preview",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Bottom Floating Live Adjust Drawer inside Preview
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = showAdjustPanel,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Column {
                    QuickLabelsAndFadeCard(
                        settings = settings,
                        onSettingsChange = onSettingsChange
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }

            SmallGlassChip(
                label = if (showAdjustPanel) "Hide Fade & Labels" else "Adjust Fade & Labels",
                icon = if (showAdjustPanel) Icons.Rounded.Visibility else Icons.Rounded.Opacity,
                active = showAdjustPanel,
                onClick = onToggleAdjustPanel
            )
        }
    }
}

@Composable
private fun MockAppIcon(label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            color = Color(0x4DFFFFFF),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .size(52.dp)
                .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(16.dp))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Home,
                    contentDescription = null,
                    tint = Color(0x66FFFFFF),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(text = label, color = Color(0xDDFFFFFF), fontSize = 11.sp)
    }
}

@Composable
private fun TelemetryPill(text: String) {
    Surface(
        color = Color(0xA60B1324),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.border(1.dp, Color(0x2B7EB2FF), RoundedCornerShape(12.dp))
    ) {
        Text(
            text = text,
            color = Color(0xFFC5DAF8),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun SmallGlassChip(
    label: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit
) {
    val bg = if (active) Color(0xCC244785) else Color(0xB80E182E)
    val border = if (active) Color(0x997EB2FF) else Color(0x337EB2FF)
    Surface(
        color = bg,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = Color(0xFF9EC5FF), modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = Color(0xFFDCEBFF), fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomizeSkySheetContent(
    settings: SkySettings,
    onSettingsChange: (SkySettings) -> Unit,
    hasBackgroundLocation: Boolean,
    onRequestBackgroundLocation: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp)
    ) {
        Text(
            text = "Sky Map & Wallpaper Settings",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Text(
            text = "Changes update both this preview and your Live Wallpaper immediately.",
            color = Color(0xFF93ACCF),
            fontSize = 12.sp
        )

        Spacer(Modifier.height(16.dp))
        SectionTitle("Overlay & Line Brightness")
        BrightnessSliderRow(
            title = "Lines Between Stars",
            value = settings.constellationLineOpacity,
            enabled = settings.showConstellationLines,
            onValueChange = { onSettingsChange(settings.copy(constellationLineOpacity = it)) }
        )
        Spacer(Modifier.height(4.dp))
        BrightnessSliderRow(
            title = "Overlays & Labels (Names, Grid, Horizon)",
            value = settings.overlayBrightness,
            enabled = true,
            onValueChange = { onSettingsChange(settings.copy(overlayBrightness = it)) }
        )

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = Color(0x227EB2FF))
        Spacer(Modifier.height(12.dp))

        SectionTitle("Labels & Astronomical Layers")
        LayerSwitch("Star Names (Sirius, Polaris, Vega...)", settings.showStarNames) {
            onSettingsChange(settings.copy(showStarNames = it))
        }
        LayerSwitch("Constellation Names", settings.showConstellationLabels) {
            onSettingsChange(settings.copy(showConstellationLabels = it))
        }
        LayerSwitch("Lines Between Stars (Stellarium)", settings.showConstellationLines) {
            onSettingsChange(settings.copy(showConstellationLines = it))
        }
        LayerSwitch("Milky Way Galactic Band", settings.showMilkyWay) {
            onSettingsChange(settings.copy(showMilkyWay = it))
        }
        LayerSwitch("Planets, Sun & Real Moon Phase", settings.showPlanets) {
            onSettingsChange(settings.copy(showPlanets = it))
        }
        LayerSwitch("Messier Deep Sky Objects (M1–M110)", settings.showMessier) {
            onSettingsChange(settings.copy(showMessier = it))
        }
        LayerSwitch("Altitude Grid & Horizon", settings.showGrid) {
            onSettingsChange(settings.copy(showGrid = it))
        }
        LayerSwitch("Ecliptic Path", settings.showEcliptic) {
            onSettingsChange(settings.copy(showEcliptic = it))
        }
        LayerSwitch("Always Dark Sky (Show stars in daytime)", settings.alwaysDarkSky) {
            onSettingsChange(settings.copy(alwaysDarkSky = it))
        }
        LayerSwitch("Coordinate & Sidereal Time Stamp", settings.showInfoStamp) {
            onSettingsChange(settings.copy(showInfoStamp = it))
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = Color(0x227EB2FF))
        Spacer(Modifier.height(12.dp))

        SectionTitle("Sky Palette")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SkyTheme.entries.forEach { theme ->
                FilterChip(
                    selected = settings.theme == theme,
                    onClick = { onSettingsChange(settings.copy(theme = theme)) },
                    label = { Text(theme.label, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF234785),
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        SectionTitle("Zenith Field of View: ${settings.fovDeg.toInt()}°")
        Text(
            text = if (settings.fovDeg >= 172f) "Full 180° Horizon Planisphere Dome" else "Overhead Portrait Sky Fill",
            color = Color(0xFF8AA4CC),
            fontSize = 11.sp
        )
        Slider(
            value = settings.fovDeg,
            onValueChange = { onSettingsChange(settings.copy(fovDeg = it)) },
            valueRange = 105f..180f
        )

        SectionTitle("Star Depth: Mag ${String.format(Locale.US, "%.1f", settings.limitingMagnitude)}")
        Text(
            text = "4.5 = City Sky · 6.5 = Naked-Eye Dark Sky · 6.8 = All 12,443 Hipparcos Stars",
            color = Color(0xFF8AA4CC),
            fontSize = 11.sp
        )
        Slider(
            value = settings.limitingMagnitude,
            onValueChange = { onSettingsChange(settings.copy(limitingMagnitude = it)) },
            valueRange = 4.5f..6.8f
        )

        SectionTitle("Orientation")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = settings.rotationDeg == 0f,
                onClick = { onSettingsChange(settings.copy(rotationDeg = 0f)) },
                label = { Text("North Up") }
            )
            FilterChip(
                selected = settings.rotationDeg == 180f,
                onClick = { onSettingsChange(settings.copy(rotationDeg = 180f)) },
                label = { Text("South Up") }
            )
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = Color(0x227EB2FF))
        Spacer(Modifier.height(12.dp))
        SectionTitle("Static Wallpaper Auto-Refresh (WorkManager)")
        Text(
            text = "Only needed if using static 'Apply Now' instead of Live Wallpaper.",
            color = Color(0xFF8AA4CC),
            fontSize = 11.sp
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AutoUpdateInterval.entries.forEach { interval ->
                FilterChip(
                    selected = settings.autoUpdateInterval == interval,
                    onClick = { onSettingsChange(settings.copy(autoUpdateInterval = interval)) },
                    label = { Text(interval.label, fontSize = 12.sp) }
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = Color(0x227EB2FF))
        Spacer(Modifier.height(12.dp))
        BackgroundLocationSection(
            settings = settings,
            hasBackgroundLocation = hasBackgroundLocation,
            onSettingsChange = onSettingsChange,
            onRequestBackgroundLocation = onRequestBackgroundLocation
        )

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = Color(0x227EB2FF))
        Spacer(Modifier.height(12.dp))
        AboutSection()
    }
}

/**
 * Opt-in background location. Android 10+ needs the separate "Allow all the time" grant, which
 * Android 11+ only offers from the system settings page; the request button handles both.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackgroundLocationSection(
    settings: SkySettings,
    hasBackgroundLocation: Boolean,
    onSettingsChange: (SkySettings) -> Unit,
    onRequestBackgroundLocation: () -> Unit
) {
    val needsGrant = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    val enabled = settings.backgroundLocationInterval != BackgroundLocationInterval.OFF
    SectionTitle("Background Location Refresh")
    Text(
        text = "Lets the Live Wallpaper and auto-refresh re-detect where you are without opening the app, " +
            "so the sky follows you when you travel. Uses low-power (Wi-Fi/cell) positioning and never " +
            "leaves the device. Off = location updates only while the app is open.",
        color = Color(0xFF8AA4CC),
        fontSize = 11.sp,
        lineHeight = 16.sp
    )
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BackgroundLocationInterval.entries.forEach { interval ->
            FilterChip(
                selected = settings.backgroundLocationInterval == interval,
                onClick = { onSettingsChange(settings.copy(backgroundLocationInterval = interval)) },
                label = { Text(interval.label, fontSize = 12.sp) }
            )
        }
    }
    if (enabled && needsGrant) {
        Spacer(Modifier.height(8.dp))
        if (hasBackgroundLocation) {
            Text(
                text = "\u2713 Location allowed all the time",
                color = Color(0xFF8FD99A),
                fontSize = 12.sp
            )
        } else {
            Text(
                text = "Android needs location set to \u201cAllow all the time\u201d for this to work. " +
                    "Until then the last fix saved while the app was open is used.",
                color = Color(0xFFF0C674),
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = onRequestBackgroundLocation) {
                Text("Allow all the time\u2026", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun AboutSection() {
    val uriHandler = LocalUriHandler.current
    SectionTitle("About Zenith Sky")
    Text(
        text = "Made by hellacopta. Coded with Antigravity and Claude.",
        color = Color(0xFFDCEBFF),
        fontSize = 12.sp,
        lineHeight = 17.sp
    )
    Spacer(Modifier.height(10.dp))
    SectionTitle("Data Credits")
    CreditLine(
        title = "Constellation lines & names",
        body = "Stellarium “Modern” sky culture, © the Stellarium team. Licensed CC BY-SA 4.0.",
        linkLabel = "stellarium.org",
        url = "https://stellarium.org/",
        onOpen = uriHandler::openUri
    )
    CreditLine(
        title = "Stars, star names, Milky Way & Messier objects",
        body = "d3-celestial data files, © 2015–2020 Olaf Frohn, BSD 3-Clause License. Star data from the ESA Hipparcos catalogue via XHIP (Anderson & Francis 2012); Messier data by Hartmut Frommert, SEDS.",
        linkLabel = "github.com/ofrohn/d3-celestial",
        url = "https://github.com/ofrohn/d3-celestial",
        onOpen = uriHandler::openUri
    )
    CreditLine(
        title = "Sun, Moon & planet positions",
        body = "Algorithms after Paul Schlyter and Jean Meeus, Astronomical Algorithms (1998).",
        linkLabel = null,
        url = null,
        onOpen = uriHandler::openUri
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = "12,443 Hipparcos stars to magnitude 6.8 · 88 constellations · 5-tier Milky Way contours · 110 Messier objects. Full notices ship with the source as CREDITS.md.",
        color = Color(0xFF6F87AD),
        fontSize = 11.sp,
        lineHeight = 16.sp
    )
}

@Composable
private fun CreditLine(
    title: String,
    body: String,
    linkLabel: String?,
    url: String?,
    onOpen: (String) -> Unit
) {
    Column(modifier = Modifier.padding(bottom = 8.dp)) {
        Text(title, color = Color(0xFFAEC9F5), fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(body, color = Color(0xFF93ACCF), fontSize = 11.sp, lineHeight = 16.sp)
        if (linkLabel != null && url != null) {
            Text(
                text = linkLabel,
                color = Color(0xFF7EB2FF),
                fontSize = 11.sp,
                modifier = Modifier.clickable { runCatching { onOpen(url) } }
            )
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        color = Color(0xFFAEC9F5),
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        modifier = Modifier.padding(bottom = 4.dp)
    )
}

@Composable
private fun LayerSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color(0xFFDCEBFF), fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocationPickerDialog(
    settings: SkySettings,
    onDismiss: () -> Unit,
    onUseLiveGps: () -> Unit,
    onSelectManual: (Double, Double, String) -> Unit
) {
    var latText by remember { mutableStateOf(String.format(Locale.US, "%.4f", settings.latitude)) }
    var lonText by remember { mutableStateOf(String.format(Locale.US, "%.4f", settings.longitude)) }
    var labelText by remember { mutableStateOf(settings.locationLabel) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E172B),
        title = { Text("Observer Location", color = Color.White) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onUseLiveGps,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Use Current GPS Location")
                }

                Text("Or preview another sky on Earth:", color = Color(0xFF9EB6DB), fontSize = 12.sp)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PRESET_CITIES.forEach { city ->
                        FilterChip(
                            selected = false,
                            onClick = { onSelectManual(city.lat, city.lon, city.name) },
                            label = { Text(city.name, fontSize = 11.sp) }
                        )
                    }
                }

                HorizontalDivider(color = Color(0x227EB2FF))
                Text("Custom Coordinates:", color = Color(0xFF9EB6DB), fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = { latText = it },
                        label = { Text("Latitude") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lonText,
                        onValueChange = { lonText = it },
                        label = { Text("Longitude") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = labelText,
                    onValueChange = { labelText = it },
                    label = { Text("Location Name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val lat = latText.toDoubleOrNull()?.coerceIn(-90.0, 90.0)
                    val lon = lonText.toDoubleOrNull()?.coerceIn(-180.0, 180.0)
                    if (lat != null && lon != null) {
                        val name = labelText.ifBlank { LocationRepository.formatCoords(lat, lon) }
                        onSelectManual(lat, lon, name)
                    }
                }
            ) {
                Text("Apply Coordinates")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
