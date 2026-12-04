package com.zenithsky.wallpaper.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.zenithsky.wallpaper.astronomy.AstronomyMath
import com.zenithsky.wallpaper.astronomy.SkyCatalog
import com.zenithsky.wallpaper.astronomy.SkyTransform
import com.zenithsky.wallpaper.astronomy.SolarSystemEphemeris
import com.zenithsky.wallpaper.data.LocationRepository
import com.zenithsky.wallpaper.data.SkySettings
import com.zenithsky.wallpaper.data.SkyTheme
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class SkyRenderTelemetry(
    val lstFormatted: String,
    val sunAltitudeDeg: Double,
    val twilightStatus: String,
    val moonPhaseName: String,
    val moonIlluminationPct: Int,
    val visiblePlanets: List<String>,
    val visibleStarCount: Int
)

/**
 * Renders the authentic overhead sky map for any geographic location and timestamp
 * onto an Android [Canvas] using Hipparcos stars, Stellarium constellations,
 * real Milky Way contours, Messier DSOs, and live Solar System ephemeris.
 */
class SkyMapRenderer(private val catalog: SkyCatalog) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mwPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val eclipticPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val constLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val spikePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val dsoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val constLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val planetLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val stampPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    }

    private val reusablePath = Path()
    private val enuBuf = DoubleArray(3)
    private val enuBuf2 = DoubleArray(3)
    private val xyBuf = FloatArray(2)
    private val xyBuf2 = FloatArray(2)

    fun render(
        canvas: Canvas,
        width: Int,
        height: Int,
        settings: SkySettings,
        epochMillis: Long = System.currentTimeMillis()
    ): SkyRenderTelemetry {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val minDim = min(w, h)
        val maxDim = max(w, h)
        val densityScale = (minDim / 1080f).coerceIn(0.45f, 2.5f)

        val jd = AstronomyMath.epochMillisToJulianDate(epochMillis)
        val transform = SkyTransform(
            jd = jd,
            latDeg = settings.latitude,
            lonDeg = settings.longitude,
            rotationDeg = settings.rotationDeg.toDouble()
        )
        val solarSystem = SolarSystemEphemeris.computeAll(jd)

        // Compute Sun altitude & azimuth for realistic twilight atmosphere
        transform.ofDateToEnu(solarSystem.sun.raDeg, solarSystem.sun.decDeg, enuBuf)
        val sunHoriz = transform.enuToHorizontal(enuBuf[0], enuBuf[1], enuBuf[2])
        val sunUp = enuBuf[2]
        val sunEast = enuBuf[0]
        val sunNorth = enuBuf[1]

        // Stereographic horizon radius: for FOV=180 deg, fits inside minDim * 0.46;
        // for narrower overhead FOV (e.g., 145-155 deg), fills portrait wallpaper edge-to-edge!
        val baseHalf = if (settings.fovDeg >= 175f) minDim * 0.465f else maxDim * 0.52f
        val horizonRadiusPx = SkyTransform.horizonRadiusForFov(baseHalf, settings.fovDeg)

        val palette = paletteForTheme(settings.theme, sunHoriz.altitudeDeg, settings.alwaysDarkSky)
        val starVisibilityFactor = computeStarVisibility(sunHoriz.altitudeDeg, settings.alwaysDarkSky)

        // 1. Sky Background Dome + Subtle Atmospheric Twilight Glow
        drawSkyBackground(
            canvas, w, h, cx, cy, horizonRadiusPx, palette,
            sunHoriz.altitudeDeg, sunEast, sunNorth, settings.alwaysDarkSky
        )

        // Clip celestial objects gently when showing full 180-deg dome
        val clipToHorizon = settings.fovDeg >= 172f
        if (clipToHorizon) {
            canvas.save()
            reusablePath.reset()
            reusablePath.addCircle(cx, cy, horizonRadiusPx, Path.Direction.CW)
            canvas.clipPath(reusablePath)
        }

        // 2. Real 5-Tier Milky Way Band
        if (settings.showMilkyWay && starVisibilityFactor > 0.15f) {
            drawMilkyWay(
                canvas, transform, cx, cy, horizonRadiusPx,
                palette, starVisibilityFactor
            )
        }

        val lineOpacity = settings.constellationLineOpacity.coerceIn(0f, 1f)
        val overlayOpacity = settings.overlayBrightness.coerceIn(0f, 1f)

        // 3. Optional Subtle Alt-Az Grid & Ecliptic Line
        if (settings.showGrid && overlayOpacity > 0.01f) {
            drawAltAzGrid(canvas, cx, cy, horizonRadiusPx, densityScale, palette, settings.rotationDeg, overlayOpacity)
        }
        if (settings.showEcliptic && overlayOpacity > 0.01f) {
            drawEcliptic(canvas, jd, transform, cx, cy, horizonRadiusPx, densityScale, palette, overlayOpacity)
        }

        // 4. Stellarium Authentic Constellation Lines
        if (settings.showConstellationLines && lineOpacity > 0.01f && starVisibilityFactor > 0.1f) {
            drawConstellationLines(
                canvas, transform, cx, cy, horizonRadiusPx, densityScale,
                palette, starVisibilityFactor, lineOpacity
            )
        }

        // 5. Real Messier Deep Sky Objects
        if (settings.showMessier && overlayOpacity > 0.01f && starVisibilityFactor > 0.25f) {
            drawMessierObjects(
                canvas, transform, cx, cy, horizonRadiusPx, densityScale,
                palette, starVisibilityFactor, overlayOpacity
            )
        }

        // Track occupied label rectangles to avoid overlapping text
        val placedLabels = ArrayList<RectF>(96)

        // 6. Real Hipparcos Stars (all 12,443 stars up to limiting magnitude!)
        val visibleStars = drawStars(
            canvas, transform, cx, cy, w, h, horizonRadiusPx, densityScale,
            settings, palette, starVisibilityFactor, overlayOpacity, placedLabels
        )

        // 7. Real Constellation Labels
        if (settings.showConstellationLabels && overlayOpacity > 0.01f && starVisibilityFactor > 0.15f) {
            drawConstellationLabels(
                canvas, transform, cx, cy, w, h, horizonRadiusPx, densityScale,
                palette, starVisibilityFactor, overlayOpacity, placedLabels
            )
        }

        // 8. Real Solar System: Planets, Moon (with exact phase!), and Sun
        val visiblePlanets = if (settings.showPlanets) {
            drawSolarSystem(
                canvas, solarSystem, transform, cx, cy, w, h, horizonRadiusPx,
                densityScale, palette, sunEast, sunNorth, sunUp, overlayOpacity, placedLabels
            )
        } else {
            emptyList()
        }

        if (clipToHorizon) {
            canvas.restore()
            // Draw crisp horizon ring & cardinal markers outside clip
            if (settings.showGrid && overlayOpacity > 0.01f) {
                drawHorizonRingAndCardinals(
                    canvas, cx, cy, horizonRadiusPx, densityScale, palette, settings.rotationDeg, overlayOpacity
                )
            }
        }

        // 9. Optional Minimalist Astronomical Info Stamp
        val lstStr = AstronomyMath.formatSiderealTime(transform.lstDeg)
        if (settings.showInfoStamp && overlayOpacity > 0.01f) {
            drawInfoStamp(canvas, w, h, densityScale, settings, lstStr, palette, overlayOpacity)
        }

        return SkyRenderTelemetry(
            lstFormatted = lstStr,
            sunAltitudeDeg = sunHoriz.altitudeDeg,
            twilightStatus = SolarSystemEphemeris.twilightLabel(sunHoriz.altitudeDeg),
            moonPhaseName = solarSystem.moon.phaseName,
            moonIlluminationPct = (solarSystem.moon.illuminatedFraction * 100.0).toInt().coerceIn(0, 100),
            visiblePlanets = visiblePlanets,
            visibleStarCount = visibleStars
        )
    }

    private fun drawSkyBackground(
        canvas: Canvas,
        w: Float,
        h: Float,
        cx: Float,
        cy: Float,
        horizonRadiusPx: Float,
        palette: ThemePalette,
        sunAltDeg: Double,
        sunEast: Double,
        sunNorth: Double,
        alwaysDarkSky: Boolean
    ) {
        val gradRadius = max(horizonRadiusPx * 1.15f, sqrt(w * w + h * h) * 0.55f)
        bgPaint.shader = RadialGradient(
            cx, cy, gradRadius,
            intArrayOf(palette.zenithColor, palette.midSkyColor, palette.horizonColor),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        bgPaint.shader = null

        // Subtle solar twilight glow toward the Sun's true compass azimuth
        if (!alwaysDarkSky && sunAltDeg > -18.0) {
            val twilightStrength = ((sunAltDeg + 18.0) / 24.0).toFloat().coerceIn(0f, 1f)
            val horizLen = sqrt(sunEast * sunEast + sunNorth * sunNorth).coerceAtLeast(1e-5)
            val gx = cx - (sunEast / horizLen * horizonRadiusPx * 0.85).toFloat()
            val gy = cy - (sunNorth / horizLen * horizonRadiusPx * 0.85).toFloat()
            val glowColor = if (sunAltDeg > 2.0) {
                Color.argb((120 * twilightStrength).toInt(), 130, 185, 255)
            } else {
                Color.argb((110 * twilightStrength).toInt(), 215, 118, 68)
            }
            glowPaint.shader = RadialGradient(
                gx, gy, horizonRadiusPx * 0.95f,
                glowColor, Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, glowPaint)
            glowPaint.shader = null
        }
    }

    private fun drawMilkyWay(
        canvas: Canvas,
        transform: SkyTransform,
        cx: Float,
        cy: Float,
        horizonRadiusPx: Float,
        palette: ThemePalette,
        visibility: Float
    ) {
        // Clip spherical polygons against plane up >= -0.25 before stereographic projection
        // so wraps around the nadir never create stray chords across the sky.
        val minUp = -0.25
        for (tier in catalog.milkyWayTiers) {
            val baseAlpha = when (tier.level) {
                1 -> 15
                2 -> 18
                3 -> 22
                4 -> 26
                else -> 32
            }
            val alpha = (baseAlpha * visibility).toInt().coerceIn(0, 80)
            if (alpha <= 0) continue

            mwPaint.color = Color.argb(
                alpha,
                Color.red(palette.milkyWayTint),
                Color.green(palette.milkyWayTint),
                Color.blue(palette.milkyWayTint)
            )

            reusablePath.reset()
            reusablePath.fillType = Path.FillType.EVEN_ODD

            for (ring in tier.rings) {
                val nPts = ring.size / 3
                if (nPts < 3) continue
                val clipped = clipRingAbovePlane(ring, nPts, transform, minUp)
                if (clipped.size < 9) continue // fewer than 3 vertices

                var started = false
                var i = 0
                while (i < clipped.size) {
                    val ok = transform.projectZenithStereographic(
                        clipped[i], clipped[i + 1], clipped[i + 2],
                        cx, cy, horizonRadiusPx, xyBuf
                    )
                    if (ok) {
                        if (!started) {
                            reusablePath.moveTo(xyBuf[0], xyBuf[1])
                            started = true
                        } else {
                            reusablePath.lineTo(xyBuf[0], xyBuf[1])
                        }
                    }
                    i += 3
                }
                if (started) reusablePath.close()
            }
            canvas.drawPath(reusablePath, mwPaint)
        }
    }

    /**
     * Sutherland-Hodgman 3D half-space clipping of a celestial polygon ring against [up >= minUp].
     * Returns flat DoubleArray of [east, north, up, ...].
     */
    private fun clipRingAbovePlane(
        ring: DoubleArray,
        nPts: Int,
        transform: SkyTransform,
        minUp: Double
    ): DoubleArray {
        val out = ArrayList<Double>(nPts * 3)
        // Transform last point as initial "previous"
        transform.j2000ToEnu(
            ring[(nPts - 1) * 3],
            ring[(nPts - 1) * 3 + 1],
            ring[(nPts - 1) * 3 + 2],
            enuBuf
        )
        var pe = enuBuf[0]; var pn = enuBuf[1]; var pu = enuBuf[2]
        var pInside = pu >= minUp

        for (i in 0 until nPts) {
            transform.j2000ToEnu(ring[i * 3], ring[i * 3 + 1], ring[i * 3 + 2], enuBuf2)
            val ce = enuBuf2[0]; val cn = enuBuf2[1]; val cu = enuBuf2[2]
            val cInside = cu >= minUp

            if (cInside) {
                if (!pInside) {
                    val t = (minUp - pu) / (cu - pu)
                    out.add(pe + t * (ce - pe))
                    out.add(pn + t * (cn - pn))
                    out.add(minUp)
                }
                out.add(ce); out.add(cn); out.add(cu)
            } else if (pInside) {
                val t = (minUp - pu) / (cu - pu)
                out.add(pe + t * (ce - pe))
                out.add(pn + t * (cn - pn))
                out.add(minUp)
            }

            pe = ce; pn = cn; pu = cu; pInside = cInside
        }
        return out.toDoubleArray()
    }

    private fun drawAltAzGrid(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        horizonRadiusPx: Float,
        scale: Float,
        palette: ThemePalette,
        rotationDeg: Float,
        overlayOpacity: Float
    ) {
        gridPaint.color = scaleAlpha(palette.gridColor, overlayOpacity * 1.35f)
        gridPaint.strokeWidth = 1.1f * scale
        gridPaint.pathEffect = null

        // Concentric altitude circles: 30 deg and 60 deg above horizon
        for (altDeg in listOf(30.0, 60.0)) {
            val theta = (90.0 - altDeg) * AstronomyMath.DEG_TO_RAD
            val r = (horizonRadiusPx * kotlin.math.tan(theta / 2.0)).toFloat()
            canvas.drawCircle(cx, cy, r, gridPaint)
        }

        // Subtle meridian & prime vertical crosshairs through zenith
        val rotRad = rotationDeg * AstronomyMath.DEG_TO_RAD
        for (i in 0 until 4) {
            val angle = i * (PI / 2.0) + rotRad
            val dx = (sin(angle) * horizonRadiusPx).toFloat()
            val dy = (cos(angle) * horizonRadiusPx).toFloat()
            canvas.drawLine(cx, cy, cx - dx, cy - dy, gridPaint)
        }

        // Tiny zenith marker
        val zSize = 8f * scale
        canvas.drawLine(cx - zSize, cy, cx + zSize, cy, gridPaint)
        canvas.drawLine(cx, cy - zSize, cx, cy + zSize, gridPaint)
    }

    private fun drawHorizonRingAndCardinals(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        horizonRadiusPx: Float,
        scale: Float,
        palette: ThemePalette,
        rotationDeg: Float,
        overlayOpacity: Float
    ) {
        gridPaint.color = scaleAlpha(palette.horizonRingColor, overlayOpacity * 1.35f)
        gridPaint.strokeWidth = 2.0f * scale
        canvas.drawCircle(cx, cy, horizonRadiusPx, gridPaint)

        constLabelPaint.color = scaleAlpha(palette.cardinalColor, overlayOpacity * 1.3f)
        constLabelPaint.textSize = 24f * scale
        val labelOffset = horizonRadiusPx + 28f * scale
        val rotRad = rotationDeg * AstronomyMath.DEG_TO_RAD
        val cardinals = listOf("N" to 0.0, "E" to 90.0, "S" to 180.0, "W" to 270.0)
        for ((lbl, azDeg) in cardinals) {
            val azRad = azDeg * AstronomyMath.DEG_TO_RAD + rotRad
            val lx = cx - (sin(azRad) * labelOffset).toFloat()
            val ly = cy - (cos(azRad) * labelOffset).toFloat() + 8f * scale
            canvas.drawText(lbl, lx, ly, constLabelPaint)
        }
    }

    private fun drawEcliptic(
        canvas: Canvas,
        jd: Double,
        transform: SkyTransform,
        cx: Float,
        cy: Float,
        horizonRadiusPx: Float,
        scale: Float,
        palette: ThemePalette,
        overlayOpacity: Float
    ) {
        val pts = SolarSystemEphemeris.eclipticCirclePoints(jd)
        eclipticPaint.color = scaleAlpha(palette.eclipticColor, overlayOpacity * 1.35f)
        eclipticPaint.strokeWidth = 1.6f * scale
        eclipticPaint.pathEffect = DashPathEffect(floatArrayOf(12f * scale, 10f * scale), 0f)

        reusablePath.reset()
        var started = false
        for (i in 0..pts.size) {
            val (ra, dec) = pts[i % pts.size]
            transform.ofDateToEnu(ra, dec, enuBuf)
            if (enuBuf[2] > -0.15 &&
                transform.projectZenithStereographic(
                    enuBuf[0], enuBuf[1], enuBuf[2],
                    cx, cy, horizonRadiusPx, xyBuf
                )
            ) {
                if (!started) {
                    reusablePath.moveTo(xyBuf[0], xyBuf[1])
                    started = true
                } else {
                    reusablePath.lineTo(xyBuf[0], xyBuf[1])
                }
            } else {
                started = false
            }
        }
        canvas.drawPath(reusablePath, eclipticPaint)
        eclipticPaint.pathEffect = null
    }

    private fun drawConstellationLines(
        canvas: Canvas,
        transform: SkyTransform,
        cx: Float,
        cy: Float,
        horizonRadiusPx: Float,
        scale: Float,
        palette: ThemePalette,
        visibility: Float,
        lineOpacity: Float
    ) {
        // Scale so 0.65 matches balanced Stellarium lines and 1.0 reaches vivid full visibility
        val lineAlpha = (Color.alpha(palette.constellationLineColor) * visibility * (lineOpacity * 1.65f))
            .toInt().coerceIn(0, 255)
        if (lineAlpha <= 0) return
        constLinePaint.color = Color.argb(
            lineAlpha,
            Color.red(palette.constellationLineColor),
            Color.green(palette.constellationLineColor),
            Color.blue(palette.constellationLineColor)
        )
        constLinePaint.strokeWidth = (1.35f + 0.65f * lineOpacity) * scale

        for (c in catalog.constellations) {
            for (poly in c.lines) {
                for (i in 0 until poly.size - 1) {
                    val s1 = catalog.starsByHip[poly[i]] ?: continue
                    val s2 = catalog.starsByHip[poly[i + 1]] ?: continue

                    transform.j2000ToEnu(s1.x, s1.y, s1.z, enuBuf)
                    transform.j2000ToEnu(s2.x, s2.y, s2.z, enuBuf2)

                    // Skip segments completely below horizon margin
                    if (enuBuf[2] < -0.12 && enuBuf2[2] < -0.12) continue

                    val ok1 = transform.projectZenithStereographic(
                        enuBuf[0], enuBuf[1], enuBuf[2], cx, cy, horizonRadiusPx, xyBuf
                    )
                    val ok2 = transform.projectZenithStereographic(
                        enuBuf2[0], enuBuf2[1], enuBuf2[2], cx, cy, horizonRadiusPx, xyBuf2
                    )
                    if (!ok1 || !ok2) continue

                    // Leave a subtle gap around the bright star cores so lines look crisp like Stellarium
                    val dx = xyBuf2[0] - xyBuf[0]
                    val dy = xyBuf2[1] - xyBuf[1]
                    val dist = sqrt(dx * dx + dy * dy)
                    val pad = 7f * scale
                    if (dist > pad * 2.4f) {
                        val ux = dx / dist
                        val uy = dy / dist
                        canvas.drawLine(
                            xyBuf[0] + ux * pad,
                            xyBuf[1] + uy * pad,
                            xyBuf2[0] - ux * pad,
                            xyBuf2[1] - uy * pad,
                            constLinePaint
                        )
                    }
                }
            }
        }
    }

    private fun drawMessierObjects(
        canvas: Canvas,
        transform: SkyTransform,
        cx: Float,
        cy: Float,
        horizonRadiusPx: Float,
        scale: Float,
        palette: ThemePalette,
        visibility: Float,
        overlayOpacity: Float
    ) {
        val alpha = (185 * visibility * overlayOpacity).toInt().coerceIn(0, 230)
        if (alpha <= 0) return
        dsoPaint.color = Color.argb(
            alpha,
            Color.red(palette.dsoColor),
            Color.green(palette.dsoColor),
            Color.blue(palette.dsoColor)
        )
        dsoPaint.strokeWidth = 1.4f * scale
        labelPaint.color = dsoPaint.color
        labelPaint.textSize = 17f * scale

        for (m in catalog.messierObjects) {
            transform.j2000ToEnu(m.x, m.y, m.z, enuBuf)
            if (enuBuf[2] < 0.03) continue // above ~2 deg altitude
            if (!transform.projectZenithStereographic(
                    enuBuf[0], enuBuf[1], enuBuf[2], cx, cy, horizonRadiusPx, xyBuf
                )
            ) continue

            val x = xyBuf[0]
            val y = xyBuf[1]
            val r = (if (m.magnitude < 5.0) 9f else 6.5f) * scale
            when (m.type) {
                "g" -> {
                    canvas.save()
                    canvas.rotate(-25f, x, y)
                    canvas.drawOval(x - r * 1.3f, y - r * 0.65f, x + r * 1.3f, y + r * 0.65f, dsoPaint)
                    canvas.restore()
                }
                "gc" -> {
                    canvas.drawCircle(x, y, r, dsoPaint)
                    canvas.drawLine(x - r, y, x + r, y, dsoPaint)
                    canvas.drawLine(x, y - r, x, y + r, dsoPaint)
                }
                "oc" -> {
                    dsoPaint.pathEffect = DashPathEffect(floatArrayOf(4f * scale, 4f * scale), 0f)
                    canvas.drawCircle(x, y, r, dsoPaint)
                    dsoPaint.pathEffect = null
                }
                else -> {
                    canvas.drawRect(x - r * 0.85f, y - r * 0.85f, x + r * 0.85f, y + r * 0.85f, dsoPaint)
                }
            }
            if (m.magnitude <= 6.5) {
                canvas.drawText(m.id, x, y - r - 4f * scale, labelPaint)
            }
        }
    }

    private fun drawStars(
        canvas: Canvas,
        transform: SkyTransform,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        horizonRadiusPx: Float,
        scale: Float,
        settings: SkySettings,
        palette: ThemePalette,
        visibility: Float,
        overlayOpacity: Float,
        placedLabels: MutableList<RectF>
    ): Int {
        var visibleCount = 0
        val maxMag = settings.limitingMagnitude.toDouble()
        val nightRedMode = settings.theme == SkyTheme.NIGHT_VISION_RED

        labelPaint.textSize = 20f * scale
        val margin = 40f * scale

        for (star in catalog.stars) {
            if (star.magnitude > maxMag) break // stars are sorted brightest-first!

            transform.j2000ToEnu(star.x, star.y, star.z, enuBuf)
            val up = enuBuf[2]
            if (up < -0.02) continue // below horizon

            if (!transform.projectZenithStereographic(
                    enuBuf[0], enuBuf[1], up, cx, cy, horizonRadiusPx, xyBuf
                )
            ) continue

            val sx = xyBuf[0]
            val sy = xyBuf[1]
            if (sx < -margin || sx > w + margin || sy < -margin || sy > h + margin) continue

            visibleCount++

            // Subtle atmospheric extinction near the horizon (alt < 12 deg)
            val extinction = if (up < 0.20) (up / 0.20).coerceIn(0.25, 1.0).toFloat() else 1f
            val effVis = visibility * extinction

            // Magnitude -> visual radius & opacity (authentic logarithmic Pogson scale feel)
            val magNorm = ((6.8 - star.magnitude) / 8.2).coerceIn(0.0, 1.0)
            val radius = (0.75f + (magNorm.pow(2.05) * 5.8).toFloat()) * scale
            val alpha = ((0.22f + magNorm.pow(1.15).toFloat() * 0.78f) * effVis * 255f)
                .toInt().coerceIn(0, 255)
            if (alpha < 8) continue

            val baseColor = if (nightRedMode) 0xFFFF5252.toInt() else star.colorArgb
            val rCol = Color.red(baseColor)
            val gCol = Color.green(baseColor)
            val bCol = Color.blue(baseColor)

            // Luminous halo glow on bright stars (mag <= 2.6)
            if (star.magnitude <= 2.6 && effVis > 0.2f) {
                val haloRadius = radius * (if (star.magnitude <= 0.6) 4.4f else 3.0f)
                val haloAlpha = (alpha * if (star.magnitude <= 0.6) 0.45f else 0.30f).toInt()
                glowPaint.shader = RadialGradient(
                    sx, sy, haloRadius,
                    Color.argb(haloAlpha, rCol, gCol, bCol),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(sx, sy, haloRadius, glowPaint)
                glowPaint.shader = null
            }

            // Delicate diffraction spikes on the brightest 0th/1st-magnitude stars (Sirius, Vega, Rigel, etc.)
            if (star.magnitude <= 0.9 && effVis > 0.35f) {
                val spikeLen = radius * (if (star.magnitude < 0.0) 5.2f else 3.6f)
                spikePaint.strokeWidth = (1.15f * scale).coerceAtLeast(1f)
                spikePaint.color = Color.argb((alpha * 0.42f).toInt(), rCol, gCol, bCol)
                canvas.drawLine(sx - spikeLen, sy, sx + spikeLen, sy, spikePaint)
                canvas.drawLine(sx, sy - spikeLen, sx, sy + spikeLen, spikePaint)
            }

            // Star disk core (bright stars have an almost pure white-hot core tinted by B-V)
            starPaint.color = Color.argb(alpha, rCol, gCol, bCol)
            canvas.drawCircle(sx, sy, radius, starPaint)
            if (star.magnitude <= 1.8) {
                starPaint.color = Color.argb(
                    alpha,
                    ((rCol + 255) / 2),
                    ((gCol + 255) / 2),
                    ((bCol + 255) / 2)
                )
                canvas.drawCircle(sx, sy, radius * 0.55f, starPaint)
            }

            // Bright named star labels (Polaris + top naked-eye navigational stars)
            if (settings.showStarNames &&
                overlayOpacity > 0.01f &&
                star.name.isNotEmpty() &&
                (star.magnitude <= 1.85 || star.hip == 11767) && // always label Polaris!
                up > 0.05 &&
                effVis > 0.3f
            ) {
                val tw = labelPaint.measureText(star.name)
                val lx = sx
                val ly = sy - radius - 8f * scale
                val rect = RectF(
                    lx - tw * 0.55f,
                    ly - 20f * scale,
                    lx + tw * 0.55f,
                    ly + 4f * scale
                )
                if (rect.left > 16f && rect.right < w - 16f &&
                    rect.top > 16f && rect.bottom < h - 16f &&
                    placedLabels.none { RectF.intersects(it, rect) }
                ) {
                    placedLabels.add(rect)
                    labelPaint.color = Color.argb(
                        (245 * effVis * overlayOpacity).toInt().coerceIn(0, 255),
                        Color.red(palette.starLabelColor),
                        Color.green(palette.starLabelColor),
                        Color.blue(palette.starLabelColor)
                    )
                    canvas.drawText(star.name, lx, ly, labelPaint)
                }
            }
        }
        return visibleCount
    }

    private fun drawConstellationLabels(
        canvas: Canvas,
        transform: SkyTransform,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        horizonRadiusPx: Float,
        scale: Float,
        palette: ThemePalette,
        visibility: Float,
        overlayOpacity: Float,
        placedLabels: MutableList<RectF>
    ) {
        constLabelPaint.textSize = 21f * scale
        constLabelPaint.letterSpacing = 0.14f
        val labelAlpha = (Color.alpha(palette.constellationLabelColor) * visibility * (overlayOpacity * 1.45f))
            .toInt().coerceIn(0, 255)
        if (labelAlpha <= 0) return
        constLabelPaint.color = Color.argb(
            labelAlpha,
            Color.red(palette.constellationLabelColor),
            Color.green(palette.constellationLabelColor),
            Color.blue(palette.constellationLabelColor)
        )

        for (c in catalog.constellations) {
            transform.j2000ToEnu(c.labelX, c.labelY, c.labelZ, enuBuf)
            if (enuBuf[2] < 0.08) continue // only label constellations clearly above horizon
            if (!transform.projectZenithStereographic(
                    enuBuf[0], enuBuf[1], enuBuf[2], cx, cy, horizonRadiusPx, xyBuf
                )
            ) continue

            val label = c.name.uppercase(Locale.US)
            val tw = constLabelPaint.measureText(label)
            val lx = xyBuf[0]
            val ly = xyBuf[1]
            val rect = RectF(
                lx - tw * 0.55f,
                ly - 22f * scale,
                lx + tw * 0.55f,
                ly + 6f * scale
            )
            if (rect.left > 24f && rect.right < w - 24f &&
                rect.top > 48f && rect.bottom < h - 48f &&
                placedLabels.none { RectF.intersects(it, rect) }
            ) {
                placedLabels.add(rect)
                canvas.drawText(label, lx, ly, constLabelPaint)
            }
        }
        constLabelPaint.letterSpacing = 0f
    }

    private fun drawSolarSystem(
        canvas: Canvas,
        solarSystem: SolarSystemEphemeris.SolarSystemSnapshot,
        transform: SkyTransform,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        horizonRadiusPx: Float,
        scale: Float,
        palette: ThemePalette,
        sunEast: Double,
        sunNorth: Double,
        sunUp: Double,
        overlayOpacity: Float,
        placedLabels: MutableList<RectF>
    ): List<String> {
        val visibleNames = ArrayList<String>()
        val nightRedMode = palette.isNightRed
        planetLabelPaint.textSize = 22f * scale

        // Sun screen position for Moon bright-limb orientation
        val sunProjected = transform.projectZenithStereographic(
            sunEast, sunNorth, sunUp, cx, cy, horizonRadiusPx, xyBuf2
        )
        val sunScreenX = xyBuf2[0]
        val sunScreenY = xyBuf2[1]

        for (body in solarSystem.allBodies) {
            transform.ofDateToEnu(body.raDeg, body.decDeg, enuBuf)
            if (enuBuf[2] < 0.0) continue // below horizon

            if (!transform.projectZenithStereographic(
                    enuBuf[0], enuBuf[1], enuBuf[2], cx, cy, horizonRadiusPx, xyBuf
                )
            ) continue

            val bx = xyBuf[0]
            val by = xyBuf[1]
            if (bx < -40f || bx > w + 40f || by < -40f || by > h + 40f) continue

            if (!body.isSun && !body.isMoon) {
                visibleNames.add(body.name)
            }

            when {
                body.isSun -> {
                    val r = 14f * scale
                    val sunCol = if (nightRedMode) 0xFFFF4D4D.toInt() else 0xFFFFE07D.toInt()
                    glowPaint.shader = RadialGradient(
                        bx, by, r * 4.5f,
                        Color.argb(145, Color.red(sunCol), Color.green(sunCol), Color.blue(sunCol)),
                        Color.TRANSPARENT, Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(bx, by, r * 4.5f, glowPaint)
                    glowPaint.shader = null

                    starPaint.color = sunCol
                    canvas.drawCircle(bx, by, r, starPaint)
                    if (overlayOpacity > 0.01f) {
                        drawBodyLabel(
                            canvas, "Sun", bx + r + 8f * scale, by + 7f * scale,
                            scaleAlpha(palette.planetLabelColor, overlayOpacity * 1.15f), placedLabels, scale
                        )
                    }
                }

                body.isMoon -> {
                    val r = 13f * scale
                    val litColor = if (nightRedMode) 0xFFFF6666.toInt() else 0xFFF2EFE4.toInt()
                    val darkColor = if (nightRedMode) 0xFF330A0A.toInt() else 0xFF1D2436.toInt()

                    // Soft lunar halo
                    glowPaint.shader = RadialGradient(
                        bx, by, r * 3.4f,
                        Color.argb(
                            (45 + 70 * body.illuminatedFraction).toInt(),
                            Color.red(litColor), Color.green(litColor), Color.blue(litColor)
                        ),
                        Color.TRANSPARENT, Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(bx, by, r * 3.4f, glowPaint)
                    glowPaint.shader = null

                    // Draw accurate lunar phase oriented toward the Sun
                    val angleToSunDeg = if (sunProjected) {
                        (atan2((sunScreenY - by).toDouble(), (sunScreenX - bx).toDouble()) *
                            AstronomyMath.RAD_TO_DEG).toFloat()
                    } else {
                        if (body.isWaxing) 0f else 180f
                    }
                    drawMoonDisk(canvas, bx, by, r, body.illuminatedFraction, angleToSunDeg, litColor, darkColor)
                    if (overlayOpacity > 0.01f) {
                        drawBodyLabel(
                            canvas, "Moon", bx + r + 8f * scale, by + 7f * scale,
                            scaleAlpha(palette.planetLabelColor, overlayOpacity * 1.15f), placedLabels, scale
                        )
                    }
                }

                else -> {
                    val r = when (body.id) {
                        "venus", "jupiter" -> 6.8f * scale
                        "mars", "saturn" -> 5.6f * scale
                        "mercury" -> 4.6f * scale
                        else -> 4.0f * scale
                    }
                    val pCol = if (nightRedMode) 0xFFFF5959.toInt() else body.colorArgb

                    glowPaint.shader = RadialGradient(
                        bx, by, r * 3.6f,
                        Color.argb(120, Color.red(pCol), Color.green(pCol), Color.blue(pCol)),
                        Color.TRANSPARENT, Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(bx, by, r * 3.6f, glowPaint)
                    glowPaint.shader = null

                    if (body.hasRings) {
                        canvas.save()
                        canvas.rotate(-22f, bx, by)
                        dsoPaint.color = Color.argb(190, Color.red(pCol), Color.green(pCol), Color.blue(pCol))
                        dsoPaint.strokeWidth = 2.0f * scale
                        canvas.drawOval(bx - r * 2.1f, by - r * 0.65f, bx + r * 2.1f, by + r * 0.65f, dsoPaint)
                        canvas.restore()
                    }

                    starPaint.color = pCol
                    canvas.drawCircle(bx, by, r, starPaint)
                    if (overlayOpacity > 0.01f) {
                        drawBodyLabel(
                            canvas, body.name, bx + r + 9f * scale, by + 7f * scale,
                            scaleAlpha(palette.planetLabelColor, overlayOpacity * 1.15f), placedLabels, scale
                        )
                    }
                }
            }
        }
        return visibleNames
    }

    private fun drawMoonDisk(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        illuminatedFraction: Double,
        sunDirectionDeg: Float,
        litColor: Int,
        darkColor: Int
    ) {
        canvas.save()
        canvas.translate(cx, cy)
        // Rotate so +X points toward the Sun (the lit limb!)
        canvas.rotate(sunDirectionDeg)

        // Base dark earthshine disk
        starPaint.color = darkColor
        canvas.drawCircle(0f, 0f, r, starPaint)

        val f = illuminatedFraction.coerceIn(0.0, 1.0)
        if (f > 0.02) {
            // Clip to the circular Moon outline
            reusablePath.reset()
            reusablePath.addCircle(0f, 0f, r, Path.Direction.CW)
            canvas.clipPath(reusablePath)

            // Draw lit semicircle on the Sun-facing (+X) side
            starPaint.color = litColor
            val oval = RectF(-r, -r, r, r)
            canvas.drawArc(oval, -90f, 180f, true, starPaint)

            // Terminator ellipse width = r * |1 - 2f|
            val termRx = (r * kotlin.math.abs(1.0 - 2.0 * f)).toFloat()
            val termOval = RectF(-termRx, -r, termRx, r)
            if (f >= 0.5) {
                // Gibbous: add lit ellipse on the (-X) side
                starPaint.color = litColor
                canvas.drawOval(termOval, starPaint)
            } else {
                // Crescent: carve dark ellipse into the (+X) side
                starPaint.color = darkColor
                canvas.drawOval(termOval, starPaint)
            }
        }
        canvas.restore()
    }

    private fun drawBodyLabel(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        color: Int,
        placedLabels: MutableList<RectF>,
        scale: Float
    ) {
        val tw = planetLabelPaint.measureText(text)
        val rect = RectF(x - 4f, y - 22f * scale, x + tw + 4f, y + 4f * scale)
        placedLabels.add(rect)
        planetLabelPaint.color = color
        canvas.drawText(text, x, y, planetLabelPaint)
    }

    private fun drawInfoStamp(
        canvas: Canvas,
        w: Float,
        h: Float,
        scale: Float,
        settings: SkySettings,
        lstStr: String,
        palette: ThemePalette,
        overlayOpacity: Float
    ) {
        stampPaint.color = scaleAlpha(palette.stampColor, overlayOpacity * 1.35f)
        stampPaint.textSize = 20f * scale
        val coords = LocationRepository.formatCoords(settings.latitude, settings.longitude)
        val text = "$coords  ·  LST $lstStr"
        canvas.drawText(text, w * 0.5f, h - 72f * scale, stampPaint)
    }

    private fun scaleAlpha(color: Int, factor: Float): Int {
        val a = (Color.alpha(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun computeStarVisibility(sunAltDeg: Double, alwaysDarkSky: Boolean): Float {
        if (alwaysDarkSky) return 1.0f
        return when {
            sunAltDeg <= -14.0 -> 1.0f
            sunAltDeg >= 2.0 -> 0.08f
            else -> ((2.0 - sunAltDeg) / 16.0).toFloat().coerceIn(0.08f, 1.0f)
        }
    }

    private data class ThemePalette(
        val zenithColor: Int,
        val midSkyColor: Int,
        val horizonColor: Int,
        val milkyWayTint: Int,
        val gridColor: Int,
        val horizonRingColor: Int,
        val cardinalColor: Int,
        val eclipticColor: Int,
        val constellationLineColor: Int,
        val constellationLabelColor: Int,
        val starLabelColor: Int,
        val planetLabelColor: Int,
        val dsoColor: Int,
        val stampColor: Int,
        val isNightRed: Boolean = false
    )

    private fun paletteForTheme(
        theme: SkyTheme,
        sunAltDeg: Double,
        alwaysDarkSky: Boolean
    ): ThemePalette {
        val dayBlend = if (alwaysDarkSky) {
            0f
        } else {
            ((sunAltDeg + 12.0) / 18.0).toFloat().coerceIn(0f, 1f)
        }

        val base = when (theme) {
            SkyTheme.STELLARIUM_MIDNIGHT -> ThemePalette(
                zenithColor = 0xFF040712.toInt(),
                midSkyColor = 0xFF081024.toInt(),
                horizonColor = 0xFF101D38.toInt(),
                milkyWayTint = 0xFF9CB8E6.toInt(),
                gridColor = 0x246A90C9,
                horizonRingColor = 0x557CA4DE,
                cardinalColor = 0xAA9AC0F5.toInt(),
                eclipticColor = 0x66D4A857,
                constellationLineColor = 0x6673A2E8,
                constellationLabelColor = 0x8C8BB8F5.toInt(),
                starLabelColor = 0xCCD8E8FF.toInt(),
                planetLabelColor = 0xFFFFE9B8.toInt(),
                dsoColor = 0xFF7AD6C2.toInt(),
                stampColor = 0x77A4BEE6
            )
            SkyTheme.AMOLED_BLACK -> ThemePalette(
                zenithColor = 0xFF000000.toInt(),
                midSkyColor = 0xFF020308.toInt(),
                horizonColor = 0xFF060914.toInt(),
                milkyWayTint = 0xFF7B93BA.toInt(),
                gridColor = 0x1E6A85B0,
                horizonRingColor = 0x446C8BB8,
                cardinalColor = 0x998CA8D4.toInt(),
                eclipticColor = 0x55C49B52,
                constellationLineColor = 0x555E88C7,
                constellationLabelColor = 0x7D7DA3DB,
                starLabelColor = 0xBBD0E0FA.toInt(),
                planetLabelColor = 0xFFFFE4A8.toInt(),
                dsoColor = 0xFF6BC4B0.toInt(),
                stampColor = 0x668DA4C7
            )
            SkyTheme.DEEP_ATLAS -> ThemePalette(
                zenithColor = 0xFF07152B.toInt(),
                midSkyColor = 0xFF0C2040.toInt(),
                horizonColor = 0xFF15325C.toInt(),
                milkyWayTint = 0xFFB8D4F5.toInt(),
                gridColor = 0x2E8EB7ED,
                horizonRingColor = 0x66A0C8FA,
                cardinalColor = 0xCCBCD8FF.toInt(),
                eclipticColor = 0x77E8BE6B,
                constellationLineColor = 0x7A8EC0FF,
                constellationLabelColor = 0xA6B5D5FF.toInt(),
                starLabelColor = 0xDDE8F2FF.toInt(),
                planetLabelColor = 0xFFFFEBB8.toInt(),
                dsoColor = 0xFF8BE8D4.toInt(),
                stampColor = 0x88B4D2F5.toInt()
            )
            SkyTheme.NIGHT_VISION_RED -> ThemePalette(
                zenithColor = 0xFF0A0101.toInt(),
                midSkyColor = 0xFF140303.toInt(),
                horizonColor = 0xFF210606.toInt(),
                milkyWayTint = 0xFF8C1C1C.toInt(),
                gridColor = 0x28CC3333,
                horizonRingColor = 0x66D93838,
                cardinalColor = 0xBBFF5959.toInt(),
                eclipticColor = 0x66CC4422,
                constellationLineColor = 0x66CC3939,
                constellationLabelColor = 0x99E04A4A.toInt(),
                starLabelColor = 0xCCFF6B6B.toInt(),
                planetLabelColor = 0xFFFF8080.toInt(),
                dsoColor = 0xFFCC4444.toInt(),
                stampColor = 0x77CC4D4D,
                isNightRed = true
            )
        }

        if (dayBlend <= 0.01f || theme == SkyTheme.NIGHT_VISION_RED) return base

        // Blend sky background toward real twilight / daylight blue
        return base.copy(
            zenithColor = blendColors(base.zenithColor, 0xFF1A4B8C.toInt(), dayBlend),
            midSkyColor = blendColors(base.midSkyColor, 0xFF3373B8.toInt(), dayBlend),
            horizonColor = blendColors(base.horizonColor, 0xFF74A8D8.toInt(), dayBlend)
        )
    }

    private fun blendColors(c1: Int, c2: Int, t: Float): Int {
        val inv = 1f - t
        val r = (Color.red(c1) * inv + Color.red(c2) * t).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) * inv + Color.green(c2) * t).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) * inv + Color.blue(c2) * t).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
}
