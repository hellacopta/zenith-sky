package com.zenithsky.wallpaper.astronomy

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Core spherical astronomy math: Julian Date, Sidereal Time, IAU J2000->Epoch precession,
 * Equatorial <-> Horizontal coordinate transformations, stereographic zenith projection,
 * and physical blackbody star color conversion from Johnson B-V color index.
 */
object AstronomyMath {
    const val DEG_TO_RAD = PI / 180.0
    const val RAD_TO_DEG = 180.0 / PI
    const val J2000_JD = 2451545.0

    fun normalizeDeg(deg: Double): Double {
        val m = deg % 360.0
        return if (m < 0.0) m + 360.0 else m
    }

    fun epochMillisToJulianDate(epochMillis: Long): Double {
        return epochMillis / 86_400_000.0 + 2440587.5
    }

    /**
     * Greenwich Mean Sidereal Time in degrees [0, 360) using Meeus Ch. 12 (Eq. 12.4).
     */
    fun gmstDegrees(jd: Double): Double {
        val d = jd - J2000_JD
        val t = d / 36525.0
        val gmst = 280.46061837 +
            360.98564736629 * d +
            0.000387933 * t * t -
            (t * t * t) / 38_710_000.0
        return normalizeDeg(gmst)
    }

    /**
     * Local Mean Sidereal Time in degrees [0, 360).
     * East longitude is positive, West longitude is negative.
     */
    fun lstDegrees(jd: Double, lonDeg: Double): Double {
        return normalizeDeg(gmstDegrees(jd) + lonDeg)
    }

    /**
     * Formats Local Sidereal Time (degrees) as "HHh MMm".
     */
    fun formatSiderealTime(lstDeg: Double): String {
        val hoursTotal = normalizeDeg(lstDeg) / 15.0
        val h = hoursTotal.toInt()
        val m = ((hoursTotal - h) * 60.0).toInt()
        return String.format("%02dh %02dm", h, m)
    }

    /**
     * Converts J2000 Equatorial (raDeg, decDeg) to 3D unit vector on the celestial sphere.
     */
    fun equatorialToUnitVector(raDeg: Double, decDeg: Double): DoubleArray {
        val ra = raDeg * DEG_TO_RAD
        val dec = decDeg * DEG_TO_RAD
        val cosDec = cos(dec)
        return doubleArrayOf(
            cosDec * cos(ra),
            cosDec * sin(ra),
            sin(dec)
        )
    }

    /**
     * Computes IAU 1976 Lieske precession 3x3 rotation matrix from J2000.0 to Julian Date [jd].
     * (Meeus, Astronomical Algorithms, Ch. 21).
     */
    fun precessionMatrixJ2000ToEpoch(jd: Double): DoubleArray {
        val t = (jd - J2000_JD) / 36525.0
        val t2 = t * t
        val t3 = t2 * t
        val arcsecToRad = DEG_TO_RAD / 3600.0

        val zeta = (2306.2181 * t + 0.30188 * t2 + 0.017998 * t3) * arcsecToRad
        val z = (2306.2181 * t + 1.09468 * t2 + 0.018203 * t3) * arcsecToRad
        val theta = (2004.3109 * t - 0.42665 * t2 - 0.041833 * t3) * arcsecToRad

        val cz = cos(z); val sz = sin(z)
        val cth = cos(theta); val sth = sin(theta)
        val czeta = cos(zeta); val szeta = sin(zeta)

        // Rz(-z) * Ry(theta) * Rz(-zeta)
        return doubleArrayOf(
            cz * cth * czeta - sz * szeta, -cz * cth * szeta - sz * czeta, -cz * sth,
            sz * cth * czeta + cz * szeta, -sz * cth * szeta + cz * czeta, -sz * sth,
            sth * czeta,                   -sth * szeta,                    cth
        )
    }

    /**
     * Direct Equatorial (of-date) -> Horizontal (Alt, Az) in degrees.
     * Azimuth is measured clockwise from North (0=N, 90=E, 180=S, 270=W).
     */
    fun equatorialOfDateToHorizontal(
        raDeg: Double,
        decDeg: Double,
        latDeg: Double,
        lstDeg: Double
    ): HorizontalCoords {
        val h = (lstDeg - raDeg) * DEG_TO_RAD
        val dec = decDeg * DEG_TO_RAD
        val lat = latDeg * DEG_TO_RAD

        val sinAlt = (sin(dec) * sin(lat) + cos(dec) * cos(lat) * cos(h)).coerceIn(-1.0, 1.0)
        val altRad = asin(sinAlt)

        val east = -cos(dec) * sin(h)
        val north = sin(dec) * cos(lat) - cos(dec) * sin(lat) * cos(h)
        val azDeg = normalizeDeg(atan2(east, north) * RAD_TO_DEG)

        return HorizontalCoords(
            altitudeDeg = altRad * RAD_TO_DEG,
            azimuthDeg = azDeg
        )
    }

    /**
     * Converts a Johnson B-V color index to a natural 24-bit ARGB color (alpha = 0xFF)
     * using Ballesteros' formula for effective temperature and a Planckian locus approximation.
     * Produces realistic blue-white (Rigel), white (Sirius), yellow (Capella), and red-orange (Betelgeuse).
     */
    fun bvToColorArgb(bv: Double): Int {
        val clampedBv = bv.coerceIn(-0.4, 2.0)
        // Ballesteros' formula (2012)
        val tempK = 4600.0 * (1.0 / (0.92 * clampedBv + 1.7) + 1.0 / (0.92 * clampedBv + 0.62))
        val t = (tempK / 100.0).coerceIn(10.0, 400.0)

        val r: Double
        val g: Double
        val b: Double

        if (t <= 66.0) {
            r = 255.0
            g = (99.4708025861 * ln(t) - 161.1195681661).coerceIn(0.0, 255.0)
            b = if (t <= 19.0) {
                0.0
            } else {
                (138.5177312231 * ln(t - 10.0) - 305.0447927307).coerceIn(0.0, 255.0)
            }
        } else {
            r = (329.698727446 * (t - 60.0).pow(-0.1332047592)).coerceIn(0.0, 255.0)
            g = (288.1221695283 * (t - 60.0).pow(-0.0755148492)).coerceIn(0.0, 255.0)
            b = 255.0
        }

        // Gently blend 22% toward white so star colors look natural and luminous like Stellarium
        val blend = 0.22
        val ri = (r * (1.0 - blend) + 255.0 * blend).toInt().coerceIn(0, 255)
        val gi = (g * (1.0 - blend) + 255.0 * blend).toInt().coerceIn(0, 255)
        val bi = (b * (1.0 - blend) + 255.0 * blend).toInt().coerceIn(0, 255)

        return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    /**
     * Multiplies two 3x3 row-major matrices A * B.
     */
    fun matMul3x3(a: DoubleArray, b: DoubleArray): DoubleArray {
        val out = DoubleArray(9)
        for (row in 0..2) {
            for (col in 0..2) {
                out[row * 3 + col] =
                    a[row * 3 + 0] * b[0 * 3 + col] +
                    a[row * 3 + 1] * b[1 * 3 + col] +
                    a[row * 3 + 2] * b[2 * 3 + col]
            }
        }
        return out
    }
}

data class HorizontalCoords(
    val altitudeDeg: Double,
    val azimuthDeg: Double
)

/**
 * Fast per-frame 3x3 orthonormal transform from Equatorial (either J2000 or of-date)
 * directly to local Horizontal unit vectors (east, north, up), with optional azimuth rotation.
 */
class SkyTransform(
    val jd: Double,
    val latDeg: Double,
    val lonDeg: Double,
    val rotationDeg: Double = 0.0
) {
    val lstDeg: Double = AstronomyMath.lstDegrees(jd, lonDeg)

    // Of-date Equatorial (x,y,z) -> Local Horizontal (east, north, up)
    private val eqOfDateToEnu: DoubleArray

    // J2000 Equatorial (x,y,z) -> Local Horizontal (east, north, up), including precession
    private val j2000ToEnu: DoubleArray

    init {
        val lst = lstDeg * AstronomyMath.DEG_TO_RAD
        val lat = latDeg * AstronomyMath.DEG_TO_RAD
        val cLst = cos(lst); val sLst = sin(lst)
        val cLat = cos(lat); val sLat = sin(lat)

        // Basis vectors of (East, North, Up) in Equatorial-of-date frame:
        // East  = (-sin(LST),          cos(LST),         0)
        // North = (-sin(lat)*cos(LST), -sin(lat)*sin(LST), cos(lat))
        // Up    = ( cos(lat)*cos(LST),  cos(lat)*sin(LST), sin(lat))
        val baseEnu = doubleArrayOf(
            -sLst,         cLst,          0.0,
            -sLat * cLst, -sLat * sLst,   cLat,
            cLat * cLst,   cLat * sLst,   sLat
        )

        val enu = if (rotationDeg != 0.0) {
            val rot = rotationDeg * AstronomyMath.DEG_TO_RAD
            val cr = cos(rot); val sr = sin(rot)
            val rMat = doubleArrayOf(
                cr, -sr, 0.0,
                sr,  cr, 0.0,
                0.0, 0.0, 1.0
            )
            AstronomyMath.matMul3x3(rMat, baseEnu)
        } else {
            baseEnu
        }

        eqOfDateToEnu = enu
        val precession = AstronomyMath.precessionMatrixJ2000ToEpoch(jd)
        j2000ToEnu = AstronomyMath.matMul3x3(enu, precession)
    }

    /**
     * Transforms a J2000 unit vector (x, y, z) into local (east, north, up) stored in [out].
     */
    fun j2000ToEnu(x: Double, y: Double, z: Double, out: DoubleArray) {
        val m = j2000ToEnu
        out[0] = m[0] * x + m[1] * y + m[2] * z
        out[1] = m[3] * x + m[4] * y + m[5] * z
        out[2] = m[6] * x + m[7] * y + m[8] * z
    }

    /**
     * Transforms an equatorial-of-date (raDeg, decDeg) into local (east, north, up) stored in [out].
     */
    fun ofDateToEnu(raDeg: Double, decDeg: Double, out: DoubleArray) {
        val ra = raDeg * AstronomyMath.DEG_TO_RAD
        val dec = decDeg * AstronomyMath.DEG_TO_RAD
        val cDec = cos(dec)
        val x = cDec * cos(ra)
        val y = cDec * sin(ra)
        val z = sin(dec)
        val m = eqOfDateToEnu
        out[0] = m[0] * x + m[1] * y + m[2] * z
        out[1] = m[3] * x + m[4] * y + m[5] * z
        out[2] = m[6] * x + m[7] * y + m[8] * z
    }

    /**
     * Converts local (east, north, up) unit vector to Alt/Az in degrees.
     */
    fun enuToHorizontal(east: Double, north: Double, up: Double): HorizontalCoords {
        val altDeg = asin(up.coerceIn(-1.0, 1.0)) * AstronomyMath.RAD_TO_DEG
        val azDeg = AstronomyMath.normalizeDeg(atan2(east, north) * AstronomyMath.RAD_TO_DEG)
        return HorizontalCoords(altDeg, azDeg)
    }

    /**
     * Stereographic projection centered on the zenith (up = 1).
     * Looking UP at the sky: North = screen UP (-Y), East = screen LEFT (-X), West = screen RIGHT (+X).
     * [horizonRadiusPx] is the pixel radius of the 0-degree horizon circle (where up = 0).
     * Returns false if point is too close to the nadir (up <= -0.95).
     */
    fun projectZenithStereographic(
        east: Double,
        north: Double,
        up: Double,
        cx: Float,
        cy: Float,
        horizonRadiusPx: Float,
        outXY: FloatArray
    ): Boolean {
        if (up <= -0.92) return false
        val denom = 1.0 + up
        val scale = horizonRadiusPx / denom
        outXY[0] = (cx - east * scale).toFloat()
        outXY[1] = (cy - north * scale).toFloat()
        return true
    }

    companion object {
        /**
         * Given a desired angular field-of-view diameter centered at zenith (e.g., 180 deg = full horizon dome,
         * 120 deg = overhead wide sky), returns the radius multiplier relative to half-viewport dimension.
         * In stereographic projection, angular distance theta from zenith maps to r = R_horizon * tan(theta / 2).
         */
        fun horizonRadiusForFov(viewportHalfMinPx: Float, fovDeg: Float): Float {
            val halfFovRad = (fovDeg.coerceIn(60f, 180f) * 0.5) * AstronomyMath.DEG_TO_RAD
            val tanHalf = kotlin.math.tan(halfFovRad / 2.0)
            return (viewportHalfMinPx / tanHalf).toFloat()
        }
    }
}
