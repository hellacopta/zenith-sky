package com.zenithsky.wallpaper.astronomy

import android.content.Context
import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Real Hipparcos star record (J2000 coordinates, visual magnitude, B-V color index, proper name).
 */
data class StarRecord(
    val hip: Int,
    val raDeg: Double,
    val decDeg: Double,
    val magnitude: Double,
    val bv: Double,
    val name: String,
    val x: Double,
    val y: Double,
    val z: Double,
    val colorArgb: Int
)

/**
 * Stellarium modern Western constellation definition using authentic Hipparcos ID polylines.
 */
data class ConstellationRecord(
    val id: String,
    val name: String,
    val englishName: String,
    val labelX: Double,
    val labelY: Double,
    val labelZ: Double,
    val lines: List<IntArray>
)

/**
 * Real Milky Way brightness contour tier (levels 1..5) stored as 3D J2000 unit-sphere rings.
 * Each ring is a flat DoubleArray of [x0, y0, z0, x1, y1, z1, ...].
 */
data class MilkyWayTier(
    val level: Int,
    val rings: List<DoubleArray>
)

/**
 * Real Messier Deep Sky Object (M1..M110).
 */
data class MessierRecord(
    val id: String,
    val name: String,
    val type: String,
    val magnitude: Double,
    val x: Double,
    val y: Double,
    val z: Double
)

/**
 * Complete offline authentic sky catalog loaded from bundled Hipparcos, Stellarium,
 * Milky Way, and Messier assets.
 */
class SkyCatalog(
    val stars: List<StarRecord>,
    val starsByHip: Map<Int, StarRecord>,
    val constellations: List<ConstellationRecord>,
    val milkyWayTiers: List<MilkyWayTier>,
    val messierObjects: List<MessierRecord>
)

object SkyCatalogLoader {

    @Volatile
    private var cachedCatalog: SkyCatalog? = null

    fun getOrLoad(context: Context): SkyCatalog {
        cachedCatalog?.let { return it }
        synchronized(this) {
            cachedCatalog?.let { return it }
            val assets = context.applicationContext.assets
            val loaded = loadFromStreams(
                starsStream = assets.open("catalog/stars.csv"),
                constellationsStream = assets.open("catalog/constellations.json"),
                milkyWayStream = assets.open("catalog/milkyway.json"),
                messierStream = assets.open("catalog/messier.json")
            )
            cachedCatalog = loaded
            return loaded
        }
    }

    fun loadFromStreams(
        starsStream: InputStream,
        constellationsStream: InputStream,
        milkyWayStream: InputStream,
        messierStream: InputStream
    ): SkyCatalog {
        // 1. Load real Hipparcos stars (already sorted brightest-first)
        val stars = ArrayList<StarRecord>(13_000)
        val starsByHip = HashMap<Int, StarRecord>(16_384)
        BufferedReader(InputStreamReader(starsStream, Charsets.UTF_8)).use { reader ->
            reader.forEachLine { line ->
                if (line.isBlank()) return@forEachLine
                val parts = line.split(',')
                if (parts.size < 5) return@forEachLine
                val hip = parts[0].toInt()
                val ra = parts[1].toDouble()
                val dec = parts[2].toDouble()
                val mag = parts[3].toDouble()
                val bv = parts[4].toDouble()
                val name = if (parts.size >= 6) parts[5] else ""
                val vec = AstronomyMath.equatorialToUnitVector(ra, dec)
                val star = StarRecord(
                    hip = hip,
                    raDeg = ra,
                    decDeg = dec,
                    magnitude = mag,
                    bv = bv,
                    name = name,
                    x = vec[0],
                    y = vec[1],
                    z = vec[2],
                    colorArgb = AstronomyMath.bvToColorArgb(bv)
                )
                stars.add(star)
                starsByHip[hip] = star
            }
        }

        // 2. Load Stellarium official constellations
        val constellationsJson = constellationsStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val constArray = JSONArray(constellationsJson)
        val constellations = ArrayList<ConstellationRecord>(constArray.length())
        for (i in 0 until constArray.length()) {
            val obj = constArray.getJSONObject(i)
            val ra = obj.getDouble("ra")
            val dec = obj.getDouble("dec")
            val vec = AstronomyMath.equatorialToUnitVector(ra, dec)
            val linesArr = obj.getJSONArray("lines")
            val lines = ArrayList<IntArray>(linesArr.length())
            for (j in 0 until linesArr.length()) {
                val poly = linesArr.getJSONArray(j)
                val hips = IntArray(poly.length()) { k -> poly.getInt(k) }
                lines.add(hips)
            }
            constellations.add(
                ConstellationRecord(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    englishName = obj.getString("english"),
                    labelX = vec[0],
                    labelY = vec[1],
                    labelZ = vec[2],
                    lines = lines
                )
            )
        }

        // 3. Load real Milky Way 5-tier contours
        val mwJson = milkyWayStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val mwArray = JSONArray(mwJson)
        val mwTiers = ArrayList<MilkyWayTier>(mwArray.length())
        for (i in 0 until mwArray.length()) {
            val obj = mwArray.getJSONObject(i)
            val level = obj.getInt("level")
            val ringsArr = obj.getJSONArray("rings")
            val rings = ArrayList<DoubleArray>(ringsArr.length())
            for (j in 0 until ringsArr.length()) {
                val pts = ringsArr.getJSONArray(j)
                val flat = DoubleArray(pts.length() * 3)
                for (k in 0 until pts.length()) {
                    val pt = pts.getJSONArray(k)
                    val vec = AstronomyMath.equatorialToUnitVector(pt.getDouble(0), pt.getDouble(1))
                    flat[k * 3] = vec[0]
                    flat[k * 3 + 1] = vec[1]
                    flat[k * 3 + 2] = vec[2]
                }
                rings.add(flat)
            }
            mwTiers.add(MilkyWayTier(level = level, rings = rings))
        }

        // 4. Load real Messier Deep Sky Objects
        val messierJson = messierStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val messierArray = JSONArray(messierJson)
        val messierObjects = ArrayList<MessierRecord>(messierArray.length())
        for (i in 0 until messierArray.length()) {
            val obj = messierArray.getJSONObject(i)
            val vec = AstronomyMath.equatorialToUnitVector(obj.getDouble("ra"), obj.getDouble("dec"))
            messierObjects.add(
                MessierRecord(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    type = obj.getString("type"),
                    magnitude = obj.getDouble("mag"),
                    x = vec[0],
                    y = vec[1],
                    z = vec[2]
                )
            )
        }

        return SkyCatalog(
            stars = stars,
            starsByHip = starsByHip,
            constellations = constellations,
            milkyWayTiers = mwTiers,
            messierObjects = messierObjects
        )
    }
}
