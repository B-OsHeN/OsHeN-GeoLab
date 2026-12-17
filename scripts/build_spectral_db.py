#!/usr/bin/env python3
"""Build app/src/main/assets/spectral.db from the USGS Spectral Library v7 ASCII archive.

Usage: python3 scripts/build_spectral_db.py <ASCIIdata_splib07a.zip> <out.db> [ecostress.pickle wl_um.npy]

Optional ECOSTRESS VSWIR subset (pre-resampled pickle + wavelength grid) is merged as
additional rows (instrument='ECOSTRESS', names 'ECOSTRESS <group> <nn>').

Every spectrum is linearly resampled to a common 0.40-2.50 um grid (0.01 um step,
211 bands, float32) so SAM matching is fast and comparable across instruments.
Source: USGS Spectral Library Version 7 (Kokaly et al., 2017; public domain).
"""
import os
import re
import sqlite3
import struct
import sys
import zipfile

import math

STEP = 0.01
WMIN = 0.40
WMAX = 2.50
NB = int(round((WMAX - WMIN) / STEP)) + 1  # 211
GRID = [WMIN + i * STEP for i in range(NB)]

CHAPTERS = {
    "ChapterA_ArtificialMaterials": "Artificial materials",
    "ChapterC_Coatings": "Coatings",
    "ChapterL_Liquids": "Liquids",
    "ChapterM_Minerals": "Minerals",
    "ChapterO_OrganicCompounds": "Organic compounds",
    "ChapterS_SoilsAndMixtures": "Soils & mixtures",
    "ChapterV_Vegetation": "Vegetation",
}


def read_wavelengths(z, prefix):
    for n in z.namelist():
        if n.endswith(".txt") and os.path.basename(n).startswith(prefix):
            vals = []
            for line in z.read(n).decode("latin1").splitlines():
                line = line.strip()
                if not line or line.startswith("splib07a") or line.startswith("Wavelength"):
                    continue
                try:
                    vals.append(float(line.split()[0]))
                except ValueError:
                    pass
            return vals
    return []


def resample(wl, vals):
    """Linear interpolation onto GRID; returns list of 211 floats or None."""
    pts = [(w, v) for w, v in zip(wl, vals) if -1e30 < v < 1e30 and w > 0]
    if len(pts) < 8:
        return None
    wl_s = [p[0] for p in pts]
    v_s = [p[1] for p in pts]
    if wl_s[0] > GRID[0] + 0.02 or wl_s[-1] < GRID[-1] - 0.02:
        return None
    out = []
    j = 0
    for w in GRID:
        while j + 1 < len(wl_s) - 1 and wl_s[j + 1] < w:
            j += 1
        w0, w1 = wl_s[j], wl_s[j + 1]
        if w <= w0:
            v = v_s[j]
        elif w >= w1:
            v = v_s[j + 1]
        else:
            t = (w - w0) / (w1 - w0) if w1 > w0 else 0.0
            v = v_s[j] * (1 - t) + v_s[j + 1] * t
        out.append(round(float(v), 6))
    return out


def clean_name(base):
    s = re.sub(r"^splib07a_", "", base)
    s = re.sub(r"_(AREF|BREF|TRAN|RREF|DRIF|EMISS|OTHER).*$", "", s)
    return s.replace("_", " ").strip()


def main():
    if len(sys.argv) not in (3, 5):
        print(__doc__)
        sys.exit(1)
    zp, outp = sys.argv[1], sys.argv[2]
    z = zipfile.ZipFile(zp)
    wl_cache = {
        "BECK": read_wavelengths(z, "splib07a_Wavelengths_BECK"),
        "ASD": read_wavelengths(z, "splib07a_Wavelengths_ASD"),
        "AVIRIS": read_wavelengths(z, "splib07a_Wavelengths_AVIRIS"),
        "NIC4": read_wavelengths(z, "splib07a_Wavelengths_NIC4"),
    }
    print("wavelength grids:", {k: len(v) for k, v in wl_cache.items()})

    if os.path.exists(outp):
        os.remove(outp)
    db = sqlite3.connect(outp)
    db.execute("PRAGMA journal_mode=OFF")
    db.execute("PRAGMA synchronous=OFF")
    db.execute("""CREATE TABLE spectra(
        id INTEGER PRIMARY KEY,
        name TEXT NOT NULL,
        chapter TEXT NOT NULL,
        instrument TEXT NOT NULL,
        n INTEGER NOT NULL,
        refl BLOB NOT NULL
    )""")
    db.execute("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)")
    db.execute("INSERT INTO meta VALUES('grid','0.40-2.50 um, 0.01 um step, 211 float32')")
    db.execute("INSERT INTO meta VALUES('source','USGS Spectral Library Version 7 (public domain)')")
    db.execute("INSERT INTO meta VALUES('nbands',?)", (str(NB),))
    db.execute("INSERT INTO meta VALUES('wmin','0.40')")
    db.execute("INSERT INTO meta VALUES('wstep','0.01')")

    seen = set()
    n_ok = 0
    for n in sorted(z.namelist()):
        parts = n.split("/")
        if not n.endswith(".txt") or len(parts) < 3:
            continue
        chap = parts[1]
        if chap not in CHAPTERS:
            continue
        base = os.path.basename(n)
        m = re.search(r"_(BECK|ASD|AVIRIS|NIC4)[A-Za-z0-9]*_", base)
        if not m:
            # NIC4 is infrared-only; skip if unknown instrument
            continue
        inst = m.group(1)
        wl = wl_cache[inst]
        if not wl:
            continue
        vals = []
        for line in z.read(n).decode("latin1").splitlines()[1:]:
            line = line.strip()
            if not line:
                continue
            try:
                vals.append(float(line.split()[0]))
            except ValueError:
                pass
        spec = resample(wl, vals)
        if spec is None:
            continue
        # skip flat / all-invalid
        if max(spec) - min(spec) < 1e-5:
            continue
        name = clean_name(base)
        key = (chap, name)
        if key in seen:
            continue
        seen.add(key)
        blob = struct.pack("<%df" % NB, *spec)
        db.execute(
            "INSERT INTO spectra(name,chapter,instrument,n,refl) VALUES(?,?,?,?,?)",
            (name, CHAPTERS[chap], inst, NB, blob),
        )
        n_ok += 1
    if len(sys.argv) == 5:
        import pickle
        import numpy as np
        wl = [float(x) for x in np.load(sys.argv[4])]
        with open(sys.argv[3], "rb") as fh:
            lib = pickle.load(fh)
        group_names = {
            "soil": "Soils",
            "nonphotosyntheticvegetation": "Non-photosynthetic vegetation",
            "manmade": "Man-made",
            "mineral": "Minerals",
            "vegetation": "Vegetation",
            "rock": "Rocks",
            "water": "Water",
        }
        n_eco = 0
        for group, arr in lib.items():
            if group == "all":
                continue
            chap = group_names.get(group, group)
            for i, row in enumerate(np.asarray(arr)):
                spec = resample(wl, [float(v) for v in row])
                if spec is None:
                    continue
                # keep only VSWIR part (0.40-2.50 um); values may be small negative
                blob = struct.pack("<%df" % NB, *spec)
                db.execute(
                    "INSERT INTO spectra(name,chapter,instrument,n,refl) VALUES(?,?,?,?,?)",
                    ("ECOSTRESS %s %02d" % (group, i + 1), chap, "ECOSTRESS", NB, blob),
                )
                n_eco += 1
        n_ok += n_eco
        print("ecostress spectra:", n_eco)
        db.execute("INSERT INTO meta VALUES('ecostress',?)", (str(n_eco),))
    db.execute("INSERT INTO meta VALUES('count',?)", (str(n_ok),))
    db.commit()
    db.execute("VACUUM")
    db.close()
    print("spectra:", n_ok, "->", outp, os.path.getsize(outp) // 1024, "KB")


if __name__ == "__main__":
    main()
