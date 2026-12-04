package com.zenithsky.wallpaper.astronomy

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real solar system ephemeris (Sun, Moon with phase & limb orientation, and all 7 planets)
 * based on Paul Schlyter's and Jean Meeus's orbital elements and perturbations.
 * Coordinates returned are geocentric Equatorial of-date (RA, Dec in degrees).
 */
object SolarSystemEphemeris {
    private const val D2R = AstronomyMath.DEG_TO_RAD
    private const val R2D = AstronomyMath.RAD_TO_DEG

    data class CelestialBodyPosition(
        val id: String,
        val name: String,
        val raDeg: Double,
        val decDeg: Double,
        val magnitude: Double,
        val colorArgb: Int,
        val distanceAu: Double,
        val isSun: Boolean = false,
        val isMoon: Boolean = false,
        val hasRings: Boolean = false,
        /** For Moon: illuminated fraction 0.0 (New) to 1.0 (Full). */
        val illuminatedFraction: Double = 1.0,
        /** For Moon: true if waxing (New -> Full), false if waning (Full -> New). */
        val isWaxing: Boolean = true,
        /** For Moon: phase name like "Waxing Gibbous". */
        val phaseName: String = ""
    )

    data class SolarSystemSnapshot(
        val sun: CelestialBodyPosition,
        val moon: CelestialBodyPosition,
        val planets: List<CelestialBodyPosition>
    ) {
        val allBodies: List<CelestialBodyPosition>
            get() = listOf(sun, moon) + planets
    }

    /**
     * True obliquity of the ecliptic in degrees for Julian Date [jd].
     */
    fun obliquityDeg(jd: Double): Double {
        val d = jd - 2451543.5
        return 23.4393 - 3.563e-7 * d
    }

    /**
     * Computes real geocentric equatorial coordinates for Sun, Moon, and Mercury..Neptune at [jd].
     */
    fun computeAll(jd: Double): SolarSystemSnapshot {
        // Days since 2000 Jan 0.0 UT (Paul Schlyter epoch)
        val d = jd - 2451543.5
        val obl = obliquityDeg(jd) * D2R
        val cosObl = cos(obl)
        val sinObl = sin(obl)

        // --- 1. SUN ---
        val wSun = 282.9404 + 4.70935e-5 * d
        val eSun = 0.016709 - 1.151e-9 * d
        val mSun = AstronomyMath.normalizeDeg(356.0470 + 0.9856002585 * d)
        val mSunRad = mSun * D2R
        val eAnomSun = mSunRad + eSun * sin(mSunRad) * (1.0 + eSun * cos(mSunRad))
        val xvSun = cos(eAnomSun) - eSun
        val yvSun = sqrt(1.0 - eSun * eSun) * sin(eAnomSun)
        val vSun = atan2(yvSun, xvSun) * R2D
        val rSun = sqrt(xvSun * xvSun + yvSun * yvSun)
        val lonSunDeg = AstronomyMath.normalizeDeg(vSun + wSun)
        val lonSunRad = lonSunDeg * D2R

        val xSunEcl = rSun * cos(lonSunRad)
        val ySunEcl = rSun * sin(lonSunRad)
        val xSunEq = xSunEcl
        val ySunEq = ySunEcl * cosObl
        val zSunEq = ySunEcl * sinObl
        val raSun = AstronomyMath.normalizeDeg(atan2(ySunEq, xSunEq) * R2D)
        val decSun = atan2(zSunEq, sqrt(xSunEq * xSunEq + ySunEq * ySunEq)) * R2D

        val sunPos = CelestialBodyPosition(
            id = "sun",
            name = "Sun",
            raDeg = raSun,
            decDeg = decSun,
            magnitude = -26.74,
            colorArgb = 0xFFFFE58A.toInt(),
            distanceAu = rSun,
            isSun = true
        )

        // --- 2. MOON (with major lunar perturbations) ---
        val nMoon = AstronomyMath.normalizeDeg(125.1228 - 0.0529538083 * d)
        val iMoon = 5.1454
        val wMoon = AstronomyMath.normalizeDeg(318.0634 + 0.1643573223 * d)
        val aMoon = 60.2666 // Earth radii
        val eMoon = 0.054900
        val mMoon = AstronomyMath.normalizeDeg(115.3654 + 13.0649929509 * d)

        val eAnomMoon = solveKepler(mMoon * D2R, eMoon)
        val xvMoon = aMoon * (cos(eAnomMoon) - eMoon)
        val yvMoon = aMoon * sqrt(1.0 - eMoon * eMoon) * sin(eAnomMoon)
        val vMoon = atan2(yvMoon, xvMoon) * R2D
        val rMoon = sqrt(xvMoon * xvMoon + yvMoon * yvMoon)

        val nMR = nMoon * D2R
        val iMR = iMoon * D2R
        val vwMR = (vMoon + wMoon) * D2R
        val xhMoon = rMoon * (cos(nMR) * cos(vwMR) - sin(nMR) * sin(vwMR) * cos(iMR))
        val yhMoon = rMoon * (sin(nMR) * cos(vwMR) + cos(nMR) * sin(vwMR) * cos(iMR))
        val zhMoon = rMoon * (sin(vwMR) * sin(iMR))

        var lonMoon = AstronomyMath.normalizeDeg(atan2(yhMoon, xhMoon) * R2D)
        var latMoon = atan2(zhMoon, sqrt(xhMoon * xhMoon + yhMoon * yhMoon)) * R2D

        // Major lunar perturbations (Schlyter / Meeus)
        val ls = AstronomyMath.normalizeDeg(wSun + mSun)
        val lm = AstronomyMath.normalizeDeg(nMoon + wMoon + mMoon)
        val dElong = AstronomyMath.normalizeDeg(lm - ls)
        val fArg = AstronomyMath.normalizeDeg(lm - nMoon)

        lonMoon += -1.274 * sin((mMoon - 2.0 * dElong) * D2R) +
            0.658 * sin((2.0 * dElong) * D2R) -
            0.186 * sin(mSun * D2R) -
            0.059 * sin((2.0 * mMoon - 2.0 * dElong) * D2R) -
            0.057 * sin((mMoon - 2.0 * dElong + mSun) * D2R) +
            0.053 * sin((mMoon + 2.0 * dElong) * D2R) +
            0.046 * sin((2.0 * dElong - mSun) * D2R) +
            0.041 * sin((mMoon - mSun) * D2R) -
            0.035 * sin(dElong * D2R) -
            0.031 * sin((mMoon + mSun) * D2R) -
            0.015 * sin((2.0 * fArg - 2.0 * dElong) * D2R) +
            0.011 * sin((mMoon - 4.0 * dElong) * D2R)
        lonMoon = AstronomyMath.normalizeDeg(lonMoon)

        latMoon += -0.173 * sin((fArg - 2.0 * dElong) * D2R) -
            0.055 * sin((mMoon - fArg - 2.0 * dElong) * D2R) -
            0.046 * sin((mMoon + fArg - 2.0 * dElong) * D2R) +
            0.033 * sin((fArg + 2.0 * dElong) * D2R) +
            0.017 * sin((2.0 * mMoon + fArg) * D2R)

        val lonMR = lonMoon * D2R
        val latMR = latMoon * D2R
        val xMEcl = cos(lonMR) * cos(latMR)
        val yMEcl = sin(lonMR) * cos(latMR)
        val zMEcl = sin(latMR)

        val xMEq = xMEcl
        val yMEq = yMEcl * cosObl - zMEcl * sinObl
        val zMEq = yMEcl * sinObl + zMEcl * cosObl
        val raMoon = AstronomyMath.normalizeDeg(atan2(yMEq, xMEq) * R2D)
        val decMoon = atan2(zMEq, sqrt(xMEq * xMEq + yMEq * yMEq)) * R2D

        // Lunar elongation & phase
        val cosElong = (cos((lonMoon - lonSunDeg) * D2R) * cos(latMR)).coerceIn(-1.0, 1.0)
        val elongDeg = acos(cosElong) * R2D
        val phaseAngleDeg = 180.0 - elongDeg
        val illuminated = (1.0 + cos(phaseAngleDeg * D2R)) * 0.5
        val diffLon = AstronomyMath.normalizeDeg(lonMoon - lonSunDeg)
        val isWaxing = diffLon < 180.0
        val moonPhaseName = classifyMoonPhase(diffLon)

        val moonPos = CelestialBodyPosition(
            id = "moon",
            name = "Moon",
            raDeg = raMoon,
            decDeg = decMoon,
            magnitude = -12.7 + 2.5 * log10(1.0 / illuminated.coerceAtLeast(0.02)),
            colorArgb = 0xFFE8E6DC.toInt(),
            distanceAu = rMoon * 6371.0 / 149_597_870.7,
            isMoon = true,
            illuminatedFraction = illuminated,
            isWaxing = isWaxing,
            phaseName = moonPhaseName
        )

        // --- 3. PLANETS (Mercury through Neptune) ---
        val mJup = AstronomyMath.normalizeDeg(19.8950 + 0.0830853001 * d)
        val mSat = AstronomyMath.normalizeDeg(316.9670 + 0.0334442282 * d)
        val mUra = AstronomyMath.normalizeDeg(142.5905 + 0.011725806 * d)

        val planetDefs = listOf(
            PlanetElements(
                id = "mercury", name = "Mercury", color = 0xFFC7C2BA.toInt(), hMag = -0.36,
                n0 = 48.3313, nDot = 3.24587e-5, i0 = 7.0047, iDot = 5.00e-8,
                w0 = 29.1241, wDot = 1.01444e-5, a0 = 0.387098, aDot = 0.0,
                e0 = 0.205635, eDot = 5.59e-10, m0 = 168.6562, mDot = 4.0923344368
            ),
            PlanetElements(
                id = "venus", name = "Venus", color = 0xFFFFF4D6.toInt(), hMag = -4.34,
                n0 = 76.6799, nDot = 2.46590e-5, i0 = 3.3946, iDot = 2.75e-8,
                w0 = 54.8910, wDot = 1.38374e-5, a0 = 0.723330, aDot = 0.0,
                e0 = 0.006773, eDot = -1.302e-9, m0 = 48.0052, mDot = 1.6021302244
            ),
            PlanetElements(
                id = "mars", name = "Mars", color = 0xFFFF8F66.toInt(), hMag = -1.51,
                n0 = 49.5574, nDot = 2.11081e-5, i0 = 1.8497, iDot = -1.78e-8,
                w0 = 286.5016, wDot = 2.92961e-5, a0 = 1.523688, aDot = 0.0,
                e0 = 0.093405, eDot = 2.516e-9, m0 = 18.6021, mDot = 0.5240207766
            ),
            PlanetElements(
                id = "jupiter", name = "Jupiter", color = 0xFFF3D5A5.toInt(), hMag = -9.25,
                n0 = 100.4542, nDot = 2.76854e-5, i0 = 1.3030, iDot = -1.557e-7,
                w0 = 273.8777, wDot = 1.64505e-5, a0 = 5.20256, aDot = 0.0,
                e0 = 0.048498, eDot = 4.469e-9, m0 = 19.8950, mDot = 0.0830853001
            ),
            PlanetElements(
                id = "saturn", name = "Saturn", color = 0xFFEAD49A.toInt(), hMag = -9.0,
                n0 = 113.6634, nDot = 2.38980e-5, i0 = 2.4886, iDot = -1.081e-7,
                w0 = 339.3939, wDot = 2.97661e-5, a0 = 9.55475, aDot = 0.0,
                e0 = 0.055546, eDot = -9.499e-9, m0 = 316.9670, mDot = 0.0334442282,
                hasRings = true
            ),
            PlanetElements(
                id = "uranus", name = "Uranus", color = 0xFF9DE6F2.toInt(), hMag = -7.15,
                n0 = 74.0005, nDot = 1.3978e-5, i0 = 0.7733, iDot = 1.9e-8,
                w0 = 96.6612, wDot = 3.0565e-5, a0 = 19.18171, aDot = -1.55e-8,
                e0 = 0.047318, eDot = 7.45e-9, m0 = 142.5905, mDot = 0.011725806
            ),
            PlanetElements(
                id = "neptune", name = "Neptune", color = 0xFF6B9BFF.toInt(), hMag = -6.90,
                n0 = 131.7806, nDot = 3.0173e-5, i0 = 1.7700, iDot = -2.55e-7,
                w0 = 272.8461, wDot = -6.027e-6, a0 = 30.05826, aDot = 3.313e-8,
                e0 = 0.008606, eDot = 2.15e-9, m0 = 260.2471, mDot = 0.005995147
            )
        )

        val planets = planetDefs.map { p ->
            val n = AstronomyMath.normalizeDeg(p.n0 + p.nDot * d) * D2R
            val inc = (p.i0 + p.iDot * d) * D2R
            val w = AstronomyMath.normalizeDeg(p.w0 + p.wDot * d)
            val a = p.a0 + p.aDot * d
            val e = p.e0 + p.eDot * d
            val m = AstronomyMath.normalizeDeg(p.m0 + p.mDot * d)

            val eAnom = solveKepler(m * D2R, e)
            val xv = a * (cos(eAnom) - e)
            val yv = a * sqrt(1.0 - e * e) * sin(eAnom)
            val v = atan2(yv, xv) * R2D
            val r = sqrt(xv * xv + yv * yv)
            val vw = (v + w) * D2R

            var xh = r * (cos(n) * cos(vw) - sin(n) * sin(vw) * cos(inc))
            var yh = r * (sin(n) * cos(vw) + cos(n) * sin(vw) * cos(inc))
            var zh = r * (sin(vw) * sin(inc))

            // Great Inequality perturbations for Jupiter, Saturn, Uranus (Schlyter)
            if (p.id == "jupiter" || p.id == "saturn" || p.id == "uranus") {
                var lonH = atan2(yh, xh) * R2D
                var latH = atan2(zh, sqrt(xh * xh + yh * yh)) * R2D
                when (p.id) {
                    "jupiter" -> {
                        lonH += -0.332 * sin((2 * mJup - 5 * mSat - 67.6) * D2R) -
                            0.056 * sin((2 * mJup - 2 * mSat + 21.0) * D2R) +
                            0.042 * sin((3 * mJup - 5 * mSat + 21.0) * D2R) -
                            0.036 * sin((mJup - 2 * mSat) * D2R) +
                            0.022 * cos((mJup - mSat) * D2R) +
                            0.023 * sin((2 * mJup - 3 * mSat + 52.0) * D2R) -
                            0.016 * sin((mJup - 5 * mSat - 69.0) * D2R)
                    }
                    "saturn" -> {
                        lonH += 0.812 * sin((2 * mJup - 5 * mSat - 67.6) * D2R) -
                            0.229 * cos((2 * mJup - 4 * mSat - 2.0) * D2R) +
                            0.119 * sin((mJup - 2 * mSat - 3.0) * D2R) +
                            0.046 * sin((2 * mJup - 6 * mSat - 69.0) * D2R) +
                            0.014 * sin((mJup - 3 * mSat + 32.0) * D2R)
                        latH += -0.020 * cos((2 * mJup - 4 * mSat - 2.0) * D2R) +
                            0.018 * sin((2 * mJup - 6 * mSat - 49.0) * D2R)
                    }
                    "uranus" -> {
                        lonH += 0.040 * sin((mSat - 2 * mUra + 6.0) * D2R) +
                            0.035 * sin((mSat - 3 * mUra + 33.0) * D2R) -
                            0.015 * sin((mJup - mUra + 20.0) * D2R)
                    }
                }
                val lonR = lonH * D2R
                val latR = latH * D2R
                xh = r * cos(lonR) * cos(latR)
                yh = r * sin(lonR) * cos(latR)
                zh = r * sin(latR)
            }

            // Convert heliocentric ecliptic -> geocentric ecliptic
            val xg = xh + xSunEcl
            val yg = yh + ySunEcl
            val zg = zh
            val dist = sqrt(xg * xg + yg * yg + zg * zg)

            // Rotate ecliptic -> equatorial
            val xEq = xg
            val yEq = yg * cosObl - zg * sinObl
            val zEq = yg * sinObl + zg * cosObl
            val ra = AstronomyMath.normalizeDeg(atan2(yEq, xEq) * R2D)
            val dec = atan2(zEq, sqrt(xEq * xEq + yEq * yEq)) * R2D

            // Approximate visual magnitude including distance and phase angle
            val cosPhase = ((r * r + dist * dist - rSun * rSun) / (2.0 * r * dist)).coerceIn(-1.0, 1.0)
            val phaseDeg = acos(cosPhase) * R2D
            val mag = p.hMag + 5.0 * log10(r * dist) + 0.015 * phaseDeg

            CelestialBodyPosition(
                id = p.id,
                name = p.name,
                raDeg = ra,
                decDeg = dec,
                magnitude = mag,
                colorArgb = p.color,
                distanceAu = dist,
                hasRings = p.hasRings
            )
        }

        return SolarSystemSnapshot(sun = sunPos, moon = moonPos, planets = planets)
    }

    /**
     * Generates 72 real points along the Ecliptic great circle in Equatorial of-date coordinates.
     */
    fun eclipticCirclePoints(jd: Double): List<Pair<Double, Double>> {
        val obl = obliquityDeg(jd) * D2R
        val cosObl = cos(obl)
        val sinObl = sin(obl)
        return (0 until 72).map { step ->
            val lon = (step * 5.0) * D2R
            val x = cos(lon)
            val y = sin(lon) * cosObl
            val z = sin(lon) * sinObl
            val ra = AstronomyMath.normalizeDeg(atan2(y, x) * R2D)
            val dec = atan2(z, sqrt(x * x + y * y)) * R2D
            ra to dec
        }
    }

    fun twilightLabel(sunAltDeg: Double): String = when {
        sunAltDeg > 0.0 -> "Daylight"
        sunAltDeg > -6.0 -> "Civil Twilight"
        sunAltDeg > -12.0 -> "Nautical Twilight"
        sunAltDeg > -18.0 -> "Astronomical Twilight"
        else -> "Astronomical Night"
    }

    private fun classifyMoonPhase(diffLonDeg: Double): String = when {
        diffLonDeg < 11.25 || diffLonDeg >= 348.75 -> "New Moon"
        diffLonDeg < 78.75 -> "Waxing Crescent"
        diffLonDeg < 101.25 -> "First Quarter"
        diffLonDeg < 168.75 -> "Waxing Gibbous"
        diffLonDeg < 191.25 -> "Full Moon"
        diffLonDeg < 258.75 -> "Waning Gibbous"
        diffLonDeg < 281.25 -> "Last Quarter"
        else -> "Waning Crescent"
    }

    private fun solveKepler(meanAnomalyRad: Double, e: Double): Double {
        var eAnom = meanAnomalyRad + e * sin(meanAnomalyRad) * (1.0 + e * cos(meanAnomalyRad))
        for (iter in 0 until 8) {
            val delta = (eAnom - e * sin(eAnom) - meanAnomalyRad) / (1.0 - e * cos(eAnom))
            eAnom -= delta
            if (kotlin.math.abs(delta) < 1e-7) break
        }
        return eAnom
    }

    private data class PlanetElements(
        val id: String,
        val name: String,
        val color: Int,
        val hMag: Double,
        val n0: Double, val nDot: Double,
        val i0: Double, val iDot: Double,
        val w0: Double, val wDot: Double,
        val a0: Double, val aDot: Double,
        val e0: Double, val eDot: Double,
        val m0: Double, val mDot: Double,
        val hasRings: Boolean = false
    )
}
