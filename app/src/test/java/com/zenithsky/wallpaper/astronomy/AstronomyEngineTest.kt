package com.zenithsky.wallpaper.astronomy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant
import kotlin.math.abs

class AstronomyEngineTest {

    private fun loadBundledCatalog(): SkyCatalog {
        val dir = File("src/main/assets/catalog").takeIf { it.exists() }
            ?: File("app/src/main/assets/catalog")
        assertTrue("Catalog directory should exist at ${dir.absolutePath}", dir.exists())
        return SkyCatalogLoader.loadFromStreams(
            starsStream = File(dir, "stars.csv").inputStream(),
            constellationsStream = File(dir, "constellations.json").inputStream(),
            milkyWayStream = File(dir, "milkyway.json").inputStream(),
            messierStream = File(dir, "messier.json").inputStream()
        )
    }

    @Test
    fun verifyRealBundledCatalogIntegrity() {
        val catalog = loadBundledCatalog()

        // 12,443 real Hipparcos stars down to mag 6.8
        assertTrue("Expected >12,000 real Hipparcos stars, got ${catalog.stars.size}", catalog.stars.size > 12_000)

        // Brightest star must be Sirius (HIP 32349) at mag -1.44
        val sirius = catalog.starsByHip[32349]
        assertNotNull("Sirius (HIP 32349) must be in catalog", sirius)
        assertEquals("Sirius", sirius!!.name)
        assertEquals(-1.44, sirius.magnitude, 0.05)
        assertEquals(101.2872, sirius.raDeg, 0.05)
        assertEquals(-16.7161, sirius.decDeg, 0.05)

        // Polaris (HIP 11767) near North Celestial Pole
        val polaris = catalog.starsByHip[11767]
        assertNotNull("Polaris (HIP 11767) must be in catalog", polaris)
        assertEquals("Polaris", polaris!!.name)
        assertTrue("Polaris Dec should be > 89 deg", polaris.decDeg > 89.0)

        // All 88 official Stellarium constellations with 100% valid HIP line vertices
        assertEquals(88, catalog.constellations.size)
        var totalSegments = 0
        for (c in catalog.constellations) {
            for (poly in c.lines) {
                for (hip in poly) {
                    assertNotNull("Missing HIP $hip in constellation ${c.name}", catalog.starsByHip[hip])
                }
                totalSegments += (poly.size - 1).coerceAtLeast(0)
            }
        }
        assertTrue("Expected >600 Stellarium constellation line segments", totalSegments > 600)

        // 5 real Milky Way brightness tiers and 110 real Messier DSOs
        assertEquals(5, catalog.milkyWayTiers.size)
        assertEquals(110, catalog.messierObjects.size)
        assertTrue(catalog.messierObjects.any { it.id == "M31" })
        assertTrue(catalog.messierObjects.any { it.id == "M42" })
    }

    @Test
    fun verifyGmstAtJ2000Epoch() {
        val j2000Millis = Instant.parse("2000-01-01T12:00:00Z").toEpochMilli()
        val jd = AstronomyMath.epochMillisToJulianDate(j2000Millis)
        assertEquals(2451545.0, jd, 1e-6)
        val gmst = AstronomyMath.gmstDegrees(jd)
        assertEquals(280.460618, gmst, 0.001)
    }

    @Test
    fun verifyPolarisMatchesObserverLatitudeAndNorth() {
        val catalog = loadBundledCatalog()
        val polaris = catalog.starsByHip[11767]!!
        val jd = AstronomyMath.epochMillisToJulianDate(Instant.parse("2026-12-04T09:00:00Z").toEpochMilli())

        // Northern Hemisphere: San Francisco (37.7749 N, 122.4194 W)
        val sfTransform = SkyTransform(jd, latDeg = 37.7749, lonDeg = -122.4194)
        val enu = DoubleArray(3)
        sfTransform.j2000ToEnu(polaris.x, polaris.y, polaris.z, enu)
        val horizSf = sfTransform.enuToHorizontal(enu[0], enu[1], enu[2])
        assertEquals("Polaris altitude should match SF latitude within 1 deg", 37.7749, horizSf.altitudeDeg, 1.0)
        val distFromNorth = minOf(horizSf.azimuthDeg, 360.0 - horizSf.azimuthDeg)
        assertTrue("Polaris should be within 1.5 deg of due North, got az=${horizSf.azimuthDeg}", distFromNorth < 1.5)

        // Southern Hemisphere: Sydney (-33.8688 S, 151.2093 E) -> Polaris must be below horizon
        val sydTransform = SkyTransform(jd, latDeg = -33.8688, lonDeg = 151.2093)
        sydTransform.j2000ToEnu(polaris.x, polaris.y, polaris.z, enu)
        val horizSyd = sydTransform.enuToHorizontal(enu[0], enu[1], enu[2])
        assertEquals(-33.8688, horizSyd.altitudeDeg, 1.0)
    }

    @Test
    fun verifySunAtEquinoxAndSolstice() {
        // 2026 Vernal Equinox: March 20, 2026 14:46 UTC -> Sun RA ~ 0 deg, Dec ~ 0 deg
        val eqJd = AstronomyMath.epochMillisToJulianDate(Instant.parse("2026-03-20T14:46:00Z").toEpochMilli())
        val eqSun = SolarSystemEphemeris.computeAll(eqJd).sun
        val raDistFromZero = minOf(eqSun.raDeg, 360.0 - eqSun.raDeg)
        assertTrue("Vernal equinox Sun RA should be near 0 deg, got ${eqSun.raDeg}", raDistFromZero < 0.6)
        assertEquals("Vernal equinox Sun Dec should be near 0 deg", 0.0, eqSun.decDeg, 0.6)

        // 2026 June Solstice: June 21, 2026 08:24 UTC -> Sun RA ~ 90 deg, Dec ~ +23.44 deg
        val solJd = AstronomyMath.epochMillisToJulianDate(Instant.parse("2026-06-21T08:24:00Z").toEpochMilli())
        val solSun = SolarSystemEphemeris.computeAll(solJd).sun
        assertEquals("Summer solstice Sun RA should be near 90 deg", 90.0, solSun.raDeg, 0.8)
        assertEquals("Summer solstice Sun Dec should be near +23.44 deg", 23.44, solSun.decDeg, 0.3)
    }

    @Test
    fun verifyOrionMeridianOrientationMatchesRealSky() {
        val catalog = loadBundledCatalog()
        val betelgeuse = catalog.starsByHip[27989]!! // East shoulder of Orion (RA ~ 88.8 deg, Dec +7.4)
        val bellatrix = catalog.starsByHip[25336]!!  // West shoulder of Orion (RA ~ 81.3 deg, Dec +6.3)
        val rigel = catalog.starsByHip[24436]!!      // West foot of Orion (RA ~ 78.6 deg, Dec -8.2)

        // Choose a longitude/time where LST = 85 deg (~5h 40m, Orion transiting southern meridian)
        val jd = AstronomyMath.J2000_JD
        val gmst = AstronomyMath.gmstDegrees(jd)
        val lonForOrionMeridian = AstronomyMath.normalizeDeg(85.0 - gmst)
        val transform = SkyTransform(jd, latDeg = 37.77, lonDeg = lonForOrionMeridian)

        val enu = DoubleArray(3)
        val betXY = FloatArray(2)
        val belXY = FloatArray(2)
        val rigXY = FloatArray(2)
        val cx = 500f; val cy = 500f; val r = 400f

        transform.j2000ToEnu(betelgeuse.x, betelgeuse.y, betelgeuse.z, enu)
        assertTrue(transform.projectZenithStereographic(enu[0], enu[1], enu[2], cx, cy, r, betXY))

        transform.j2000ToEnu(bellatrix.x, bellatrix.y, bellatrix.z, enu)
        assertTrue(transform.projectZenithStereographic(enu[0], enu[1], enu[2], cx, cy, r, belXY))

        transform.j2000ToEnu(rigel.x, rigel.y, rigel.z, enu)
        assertTrue(transform.projectZenithStereographic(enu[0], enu[1], enu[2], cx, cy, r, rigXY))

        // Looking UP with North at top: East is LEFT (smaller X), West is RIGHT (larger X)
        assertTrue("Betelgeuse (East) should project to the left of Bellatrix (West)", betXY[0] < belXY[0])
        // Higher declination (+7.4) is closer to North (top = smaller Y) than Rigel (-8.2)
        assertTrue("Betelgeuse (+7.4 Dec) should be north/above Rigel (-8.2 Dec)", betXY[1] < rigXY[1])
    }

    @Test
    fun verifyAllSolarSystemBodiesValid() {
        val jd = AstronomyMath.epochMillisToJulianDate(Instant.parse("2026-12-04T09:00:00Z").toEpochMilli())
        val snap = SolarSystemEphemeris.computeAll(jd)
        assertEquals(7, snap.planets.size)
        for (body in snap.allBodies) {
            assertTrue("${body.name} RA out of bounds: ${body.raDeg}", body.raDeg in 0.0..360.0)
            assertTrue("${body.name} Dec out of bounds: ${body.decDeg}", body.decDeg in -90.0..90.0)
            assertTrue("${body.name} distance must be positive", body.distanceAu > 0.0)
        }
        assertTrue(snap.moon.illuminatedFraction in 0.0..1.0)
        assertTrue(abs(snap.sun.distanceAu - 1.0) < 0.03)
    }

    @Test
    fun verifyDefaultOverlayAndLineSettingsBounds() {
        val defaults = com.zenithsky.wallpaper.data.SkySettings()
        assertTrue(defaults.showStarNames)
        assertTrue(defaults.showConstellationLabels)
        assertTrue(defaults.showConstellationLines)
        assertTrue(defaults.constellationLineOpacity in 0f..1f)
        assertTrue(defaults.overlayBrightness in 0f..1f)
    }
}
