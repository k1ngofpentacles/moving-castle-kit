"""Draws the placeholder 16x16 item texture (a plain gem shape) with the standard library only.

Run from the mod root:  python -I tools/make_texture.py
Inside the kit (mods/<mod>/ next to tools/art-style/) the gem is drawn with the art kit, so it passes the style lint;
anywhere else a flat fallback is drawn. Replace the output with your own art; this script exists so the template ships
no borrowed pixels.
"""
import struct
import sys
import zlib
from pathlib import Path

sys.dont_write_bytecode = True
ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "src/main/resources/assets/examplemod/textures/item/example_item.png"
KIT_ART = ROOT.parent.parent / "tools" / "art-style"

GEM = [
    "................",
    "................",
    "......gggg......",
    ".....gggggg.....",
    "....gggggggg....",
    "...gggggggggg...",
    "..gggggggggggg..",
    "..gggggggggggg..",
    "...gggggggggg...",
    "....gggggggg....",
    ".....gggggg.....",
    "......gggg......",
    ".......gg.......",
    "................",
    "................",
    "................",
]

OUTLINE = (40, 30, 60, 255)
DARK = (90, 60, 160, 255)
MID = (140, 100, 220, 255)
LIGHT = (200, 170, 255, 255)
CLEAR = (0, 0, 0, 0)

W = H = 16


def pixel(x, y):
    # A diamond centred at (7.5, 7.5), radius 6.5, with an outline ring and a lit upper-left face.
    d = abs(x - 7.5) + abs(y - 7.5)
    if d > 7.0:
        return CLEAR
    if d > 6.0:
        return OUTLINE
    if x + y < 12 and x < 8 and y < 8 and d < 4.0:
        return LIGHT
    if x + y < 15:
        return MID
    return DARK


def png(rows):
    def chunk(tag, data):
        body = tag + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    raw = b"".join(b"\x00" + b"".join(bytes(p) for p in row) for row in rows)
    return (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", struct.pack(">IIBBBBB", W, H, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9))
            + chunk(b"IEND", b""))


if (KIT_ART / "artkit.py").exists():
    sys.path.insert(0, str(KIT_ART))
    from artkit import Sprite
    Sprite(GEM, {"g": "gem_violet"}, seed=2).save(str(OUT))
else:
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_bytes(png([[pixel(x, y) for x in range(W)] for y in range(H)]))
print("wrote", OUT)
