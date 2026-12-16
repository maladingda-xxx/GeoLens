"""Compile pinned Natural Earth 1:50m physical vectors into a small offline overview."""
import hashlib
import json
import math
import struct
from pathlib import Path
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / "build/geodata"
DEST = ROOT / "app/src/main/assets/physical.bin"
BASE = "https://raw.githubusercontent.com/nvkelso/natural-earth-vector/v5.1.2/geojson/ne_50m_"
LAYERS = {
    "land": "e874b27a51d146452be360cafb3cc50c86001074a67d534113e6534682f9826b",
    "lakes": "d350b75978b26fe839b797c2c529b2fb8f47fb3983c03f4964e36d5df9378a52",
    "rivers_lake_centerlines": "f286e0ce978fde999ca2d7a78c764be08542e19b63cded52b05c12d5173ccc51",
}


def project(lon, lat):
    y = math.asinh(math.tan(math.radians(max(-85.051128, min(lat, 85.051128)))))
    return round((lon + 180) / 360 * 65535), round((1 - y / math.pi) / 2 * 65535)


def paths(layer, checksum):
    path = CACHE / (layer + ".geojson")
    if not path.exists():
        with urlopen(BASE + path.name, timeout=40) as response:
            path.write_bytes(response.read())
    data = path.read_bytes()
    assert hashlib.sha256(data).hexdigest() == checksum
    for item in json.loads(data)["features"]:
        geometry = item["geometry"]
        coordinates = geometry["coordinates"]
        assert geometry["type"] in ("MultiPolygon", "Polygon", "MultiLineString")
        for group in coordinates if geometry["type"] == "MultiPolygon" else [coordinates]:
            for line in group:
                points = []
                for vertex in line:
                    point = project(*vertex)
                    if not points or points[-1] != point:
                        points.append(point)
                if len(points) > 1:
                    yield points


if __name__ == "__main__":
    CACHE.mkdir(parents=True, exist_ok=True)
    DEST.parent.mkdir(parents=True, exist_ok=True)
    out = bytearray()
    for name, digest in LAYERS.items():
        lines = list(paths(name, digest))
        print(name, len(lines), sum(map(len, lines)))
        out.extend(struct.pack(">I", len(lines)))
        for line in lines:
            out.extend(struct.pack(">I", len(line)))
            for x, y in line:
                out.extend(struct.pack(">HH", x, y))
    DEST.write_bytes(out)
