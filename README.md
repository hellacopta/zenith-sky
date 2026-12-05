# Zenith Sky — Real Star Map Wallpaper for Android

An Android app and Live Wallpaper that sets your wallpaper to the **real** night sky directly above your current GPS location—powered by authentic astronomical catalogs and live spherical astronomy (no generated/fake stars).

<p align="center">
  <img src="docs/screenshot-main.png" width="320" alt="Zenith Sky showing the real sky over California: Milky Way through Cygnus and Cassiopeia, Saturn and Neptune low in Aquarius, Moon 14% waning crescent">
</p>

**Download:** grab the latest APK from the [Releases](../../releases) page and sideload it (Android 8.0+). Builds there are debug-signed until a release keystore exists.

## Authentic Astronomical Data
- **12,443 real Hipparcos stars** down to magnitude 6.8 with J2000 RA/Dec, visual magnitudes, Johnson B-V color index (blackbody colors), and proper names (`app/src/main/assets/catalog/stars.csv`)
- **88 official Stellarium constellations** sourced from Stellarium's modern Western sky culture (`app/src/main/assets/catalog/constellations.json`)
- **5-tier real Milky Way galactic contours** (`app/src/main/assets/catalog/milkyway.json`)
- **110 Messier Deep Sky Objects** (`app/src/main/assets/catalog/messier.json`)
- **Live Solar System Ephemeris**: real-time Sun, Moon (with accurate illuminated phase and Sun-facing limb orientation), and Mercury–Neptune orbital positions (`SolarSystemEphemeris.kt`)
- **Exact Spherical Astronomy**: Julian Date, GMST/LST, IAU J2000-to-epoch precession, Equatorial → Horizontal (Alt/Az), and zenith stereographic projection (`AstronomyMath.kt`)

## Features
- **Live Wallpaper (`SkyLiveWallpaperService`)**: updates immediately on unlock and every 60 seconds while visible; pauses when the screen is off.
- **Location** is detected with the app open. Optionally, **Background Location Refresh** (Settings; off by default, 30 min – 12 hr) lets the Live Wallpaper and auto-refresh re-detect location while the app is closed, using low-power Wi-Fi/cell positioning; on Android 10+ this needs location set to "Allow all the time". With it off, the last fix saved by the app is reused, so open Zenith Sky once after travelling, or pin a manual location. Location never leaves the device and is excluded from Android cloud backup.
- **Static Wallpaper + Optional Auto-Refresh (`WallpaperUpdater` / `WorkManager`)**: one-tap apply to Home Screen, Lock Screen, or Both, with optional 15 min / 30 min / 1 hr background updates.
- **Interactive Controls & Preview**:
  - Toggle **Star Names**, **Constellation Names**, and **Lines Between Stars**
  - Smooth fade sliders (`0%–100%`) for **Lines Between Stars** and **Overlays & Labels**
  - Full-screen **Wallpaper Preview Mode** (Lock Screen, Home Screen, and Clean Sky mockups) with live fade/label adjustments
  - 4 sky palettes (*Stellarium Midnight*, *AMOLED Pure Black*, *Celestial Atlas*, *Night Vision Red*), FOV (`105°–180°`), limiting magnitude (`4.5–6.8`), ±12h time preview, and a link to compare side-by-side on Stellarium Web.

## Data credits
The bundled star, constellation, Milky Way and Messier data come from Stellarium (CC BY-SA 4.0) and d3-celestial (BSD-3-Clause). See [CREDITS.md](CREDITS.md) for the full notices.

## Building from Source
Requires JDK 17 and Android SDK (Platform 35):
```bash
./gradlew testDebugUnitTest assembleDebug
```
For a signed release build, place a keystore at `keystore/zenithsky-release.jks` (or configure `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) and run:
```bash
./gradlew assembleRelease
```

## License
Zenith Sky is free software: you can redistribute it and/or modify it under the terms of the **GNU General Public License v3.0 or later** (see [LICENSE](LICENSE)). Copyright (C) 2026 hellacopta. Bundled sky data keeps its own licences, listed in [CREDITS.md](CREDITS.md).
