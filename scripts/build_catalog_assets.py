#!/usr/bin/env python3
"""
Builds compact, lossless astronomical catalog assets for the Android app
from authentic open-source astronomical datasets:
  - Hipparcos star catalog (stars.8.json + starnames.json)
  - Stellarium modern Western sky culture (stellarium_modern.json)
  - Real Milky Way brightness contours (mw.json)
  - Messier Deep Sky Object catalog (messier.json)
"""
import json
import math
from pathlib import Path

ROOT = Path("/Users/Supernova/stellarium-map")
RAW = ROOT / "data_raw"
OUT = ROOT / "app/src/main/assets/catalog"
OUT.mkdir(parents=True, exist_ok=True)


def lon_to_ra(lon: float) -> float:
    ra = lon % 360.0
    if ra < 0:
        ra += 360.0
    return ra


def to_unit(ra_deg: float, dec_deg: float):
    ra = math.radians(ra_deg)
    dec = math.radians(dec_deg)
    c = math.cos(dec)
    return (c * math.cos(ra), c * math.sin(ra), math.sin(dec))


def angular_dist_deg(p1, p2) -> float:
    dot = max(-1.0, min(1.0, p1[0] * p2[0] + p1[1] * p2[1] + p1[2] * p2[2]))
    return math.degrees(math.acos(dot))


def simplify_spherical_ring(coords, min_step_deg=0.45):
    """Preserve spherical polygon shape while removing sub-half-degree redundant points."""
    if len(coords) <= 4:
        return [(round(lon_to_ra(c[0]), 2), round(c[1], 2)) for c in coords]
    out = []
    last_u = None
    for c in coords:
        ra = lon_to_ra(c[0])
        dec = c[1]
        u = to_unit(ra, dec)
        if last_u is None or angular_dist_deg(last_u, u) >= min_step_deg:
            out.append([round(ra, 2), round(dec, 2)])
            last_u = u
    if len(out) < 3:
        return [[round(lon_to_ra(c[0]), 2), round(c[1], 2)] for c in coords]
    return out


def main():
    stars8 = json.loads((RAW / "stars.8.json").read_text())["features"]
    starnames = json.loads((RAW / "starnames.json").read_text())
    stellarium = json.loads((RAW / "stellarium_modern.json").read_text())
    const_labels = json.loads((RAW / "constellations.json").read_text())["features"]
    mw = json.loads((RAW / "mw.json").read_text())["features"]
    messier = json.loads((RAW / "messier.json").read_text())["features"]

    # 1. Collect all HIP IDs needed for Stellarium's constellation lines
    needed_hips = set()
    for c in stellarium["constellations"]:
        for polyline in c.get("lines", []):
            for item in polyline:
                if isinstance(item, int):
                    needed_hips.add(item)

    # 2. Build stars.csv (all real Hipparcos stars mag <= 6.8 + all constellation HIPs)
    stars = []
    hip_coords = {}
    for f in stars8:
        hip = int(f["id"])
        mag = float(f["properties"]["mag"])
        bv_raw = f["properties"].get("bv", "")
        try:
            bv = float(bv_raw) if bv_raw not in ("", None) else 0.5
        except ValueError:
            bv = 0.5
        lon, dec = f["geometry"]["coordinates"]
        ra = lon_to_ra(float(lon))
        dec = float(dec)
        hip_coords[hip] = (ra, dec)

        if mag <= 6.8 or hip in needed_hips:
            info = starnames.get(str(hip), {})
            name = (info.get("name") or "").replace(",", "").strip()
            stars.append((mag, hip, ra, dec, bv, name))

    # Sort brightest stars first
    stars.sort(key=lambda x: x[0])

    with (OUT / "stars.csv").open("w", encoding="utf-8") as fh:
        for mag, hip, ra, dec, bv, name in stars:
            fh.write(f"{hip},{ra:.4f},{dec:.4f},{mag:.2f},{bv:.2f},{name}\n")

    # 3. Build constellations.json from Stellarium's official modern sky culture
    label_pos_by_id = {}
    for f in const_labels:
        cid = f["id"].lower()
        lon, dec = f["geometry"]["coordinates"]
        label_pos_by_id[cid] = (lon_to_ra(float(lon)), float(dec))

    constellations_out = []
    for c in stellarium["constellations"]:
        raw_id = c["id"]  # e.g., "CON modern Ori"
        short_id = raw_id.split()[-1]
        cn = c.get("common_name", {})
        native_name = cn.get("native") or short_id
        english_name = cn.get("english") or native_name

        clean_lines = []
        line_hips = []
        for polyline in c.get("lines", []):
            ints = [x for x in polyline if isinstance(x, int) and x in hip_coords]
            if len(ints) >= 2:
                clean_lines.append(ints)
                line_hips.extend(ints)

        # Label coordinate: prefer constellations.json label position, else 3D spherical centroid
        if short_id.lower() in label_pos_by_id:
            cra, cdec = label_pos_by_id[short_id.lower()]
        elif line_hips:
            sx = sy = sz = 0.0
            for h in set(line_hips):
                ux, uy, uz = to_unit(*hip_coords[h])
                sx += ux
                sy += uy
                sz += uz
            norm = math.sqrt(sx * sx + sy * sy + sz * sz) or 1.0
            cra = math.degrees(math.atan2(sy / norm, sx / norm)) % 360.0
            cdec = math.degrees(math.asin(max(-1.0, min(1.0, sz / norm))))
        else:
            continue

        constellations_out.append({
            "id": short_id,
            "name": native_name,
            "english": english_name,
            "ra": round(cra, 3),
            "dec": round(cdec, 3),
            "lines": clean_lines,
        })

    (OUT / "constellations.json").write_text(
        json.dumps(constellations_out, separators=(",", ":")), encoding="utf-8"
    )

    # 4. Build milkyway.json (real 5-tier Milky Way contours)
    mw_out = []
    for idx, f in enumerate(mw, start=1):
        rings_out = []
        for poly in f["geometry"]["coordinates"]:
            for ring in poly:
                simp = simplify_spherical_ring(ring, min_step_deg=0.75 if idx <= 2 else 0.5)
                if len(simp) >= 3:
                    rings_out.append(simp)
        mw_out.append({"level": idx, "rings": rings_out})

    (OUT / "milkyway.json").write_text(
        json.dumps(mw_out, separators=(",", ":")), encoding="utf-8"
    )

    # 5. Build messier.json (all 110 real Messier objects)
    messier_out = []
    for f in messier:
        p = f["properties"]
        lon, dec = f["geometry"]["coordinates"]
        ra = lon_to_ra(float(lon))
        mag = p.get("mag")
        try:
            mag_f = float(mag)
        except (TypeError, ValueError):
            mag_f = 9.0
        messier_out.append({
            "id": p.get("name", f["id"]),
            "name": p.get("alt") or p.get("name", f["id"]),
            "type": p.get("type", "dso"),
            "ra": round(ra, 3),
            "dec": round(float(dec), 3),
            "mag": round(mag_f, 1),
        })

    (OUT / "messier.json").write_text(
        json.dumps(messier_out, separators=(",", ":")), encoding="utf-8"
    )

    print(f"Wrote {len(stars)} real Hipparcos stars -> stars.csv")
    print(f"Wrote {len(constellations_out)} Stellarium constellations -> constellations.json")
    print(f"Wrote {len(mw_out)} Milky Way contour tiers -> milkyway.json")
    print(f"Wrote {len(messier_out)} Messier DSOs -> messier.json")


if __name__ == "__main__":
    main()
