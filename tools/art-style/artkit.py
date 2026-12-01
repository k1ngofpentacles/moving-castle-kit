"""Art kit: draw 16x16 item sprites with consistent shading habits (README.md), from a shape and materials.

A generator gives the SHAPE (rows of characters) and names a MATERIAL per character. The kit does what a pixel artist
does by habit and a generator typing hex codes does not:
  - every material is a ramp of tones whose HUE SHIFTS (shadows go cool and saturated, lights go warm and pale);
  - light comes from the TOP LEFT; form is rounded from the silhouette (a distance field), not filled flat;
  - the OUTLINE is not one colour: each edge pixel takes a dark tone of its own material, lighter on the lit side;
  - a little GRAIN breaks up flat fills; shiny materials get a glint.

    import sys, os; sys.path.insert(0, os.path.join(KIT, 'tools', 'art-style'))
    from artkit import Sprite, ramp, tone
    s = Sprite(['................', '......bbbb......', ...], {'b': 'brass', 'w': 'dark_wood', 'g': ramp('3fa66b')}, shiny='b')
    s.detail(7, 4, tone('brass', 5))          # a hand-placed pixel, from a ramp (never a bare hex)
    s.save('src/main/resources/assets/<ns>/textures/item/<name>.png')

Then `python -I tools/art-style/lint.py mods/<module> --only <name>`. Standard library only."""
import colorsys
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from pngio import write_png

TONES = 6   # per ramp: 0 = outline, 1 = deep shadow, 2 = shadow, 3 = base, 4 = light, 5 = highlight


def _hx(s):
    return int(s[0:2], 16) / 255, int(s[2:4], 16) / 255, int(s[4:6], 16) / 255


def ramp(base, shift=16.0, spread=1.0, cool=255.0, warm=48.0):
    """Six tones around a base colour ('rrggbb'). Darker tones turn toward `cool` (blue-violet) and gain saturation;
    lighter tones turn toward `warm` (yellow) and lose it. `shift` = degrees of hue turn per tone step; `spread`
    scales the value range (metals 1.2, cloth 0.8)."""
    h, s, v = colorsys.rgb_to_hsv(*_hx(base))
    out = []
    for i, t in enumerate((-0.95, -0.6, -0.3, 0.0, 0.38, 0.8)):
        target = cool if t < 0 else warm
        d = ((target - h * 360 + 180) % 360) - 180                 # shortest arc to the target hue
        turn = max(-1.0, min(1.0, d / 60.0)) * shift * abs(t) * (2.2 if i == 0 else 1.6)
        hh = ((h * 360 + turn) % 360) / 360
        vv = max(0.05, min(1.0, v * (1 + 0.62 * spread * t) + (0.10 * t if t > 0 else 0)))
        ss = max(0.0, min(1.0, s * (1 - 0.34 * t) + (0.06 if t < 0 and s > 0.05 else 0)))
        if i == 0:
            vv *= 0.7
        r, g, b = colorsys.hsv_to_rgb(hh, ss, vv)
        out.append((round(r * 255), round(g * 255), round(b * 255), 255))
    return out


# Material colours: base colours picked for this kit (not sampled from any mod's textures). Add one when a new
# material appears, so every sprite of that material shares a ramp.
MATERIALS = {
    'brass': ramp('c9973a', spread=1.2), 'gold': ramp('e8b830', spread=1.2), 'iron': ramp('9aa0a8', shift=10, spread=1.1),
    'copper': ramp('c9703d', spread=1.1), 'violet_metal': ramp('6d5a9c', spread=1.15), 'dark_metal': ramp('3a2552', spread=1.0),
    'liquid_metal': ramp('b9c4cf', shift=12, spread=1.25), 'dark_wood': ramp('6b4423'), 'pale_wood': ramp('d8d6c4', shift=12, spread=0.8),
    'stone': ramp('8a8782', shift=8, spread=0.9), 'clay': ramp('b5794a', spread=0.9), 'cloth': ramp('8d2f3a', spread=0.8),
    'parchment': ramp('dccb9a', spread=0.7), 'leather': ramp('7a4a2a', spread=0.85), 'flesh': ramp('c46a6a', spread=0.9),
    'bone': ramp('e6dcc0', spread=0.75), 'glass': ramp('bfe3ea', shift=14, spread=0.8), 'amber': ramp('e09a26', spread=1.1),
    'crystal_yellow': ramp('f0e36b', spread=1.1), 'crystal_red': ramp('e4502a', spread=1.1), 'crystal_blue': ramp('3aa0d8', spread=1.1),
    'crystal_green': ramp('4fae48', spread=1.1), 'crystal_white': ramp('dfe2f2', shift=14, spread=0.9),
    'crystal_grey': ramp('4a4654', spread=1.0), 'purple_ooze': ramp('7a2a8c', spread=1.0), 'ember': ramp('f08a2a', spread=1.2),
    'chocolate': ramp('5a3524', spread=0.95), 'foil': ramp('c8ccd4', shift=12, spread=1.2), 'dust': ramp('d8a53c', spread=1.0),
    'diamond': ramp('62d8ea', spread=1.1), 'burlap': ramp('b48c56', spread=0.85), 'meal': ramp('d8682c', spread=0.9),
    'blood': ramp('b81428', spread=1.1), 'ink': ramp('5c348c', spread=0.9), 'dark_teal': ramp('1c3c3c', shift=10, spread=0.8),
    'glow_teal': ramp('50e6c8', spread=0.9), 'violet_glass': ramp('7a48c0', spread=1.1), 'pale_violet': ramp('b9a0e8', spread=0.85),
    # neutral greys for sprites tinted at runtime (saturation 0, so the ramp never turns hue and the tint stays true)
    'tint_light': ramp('e2e2e2', spread=0.6), 'tint_mid': ramp('c4c4c4', spread=0.7), 'tint_dark': ramp('a2a2a2', spread=0.7),
    'gem_violet': ramp('9646c8', spread=1.1), 'gem_violet_dull': ramp('606080', spread=0.9),
    'gem_green': ramp('46aa50', spread=1.1), 'gem_green_dull': ramp('607860', spread=0.9),
    'light_timber': ramp('c09a60', shift=10, spread=0.7), 'aged_timber': ramp('7d6650', shift=10, spread=0.75),
    'char': ramp('2c2622', shift=6, spread=0.9), 'hemp': ramp('917f58', shift=10, spread=0.7),
    'wrought_iron': ramp('565a64', shift=10, spread=1.1),
}
SHINY = {'brass', 'gold', 'iron', 'copper', 'violet_metal', 'dark_metal', 'liquid_metal', 'glass', 'amber', 'foil',
         'diamond', 'blood', 'violet_glass', 'gem_violet', 'gem_green',
         'crystal_yellow', 'crystal_red', 'crystal_blue', 'crystal_green', 'crystal_white', 'crystal_grey'}


def tone(material, i):
    """Tone i (0 outline .. 5 highlight) of a named material or of a ramp list."""
    return (MATERIALS[material] if isinstance(material, str) else material)[max(0, min(TONES - 1, i))]


def _noise(x, y, seed):
    n = (x * 73856093) ^ (y * 19349663) ^ (seed * 83492791)
    n = ((n ^ (n >> 13)) * 1274126177) & 0xffffffff
    return ((n ^ (n >> 16)) & 0xffff) / 65535.0


class Sprite:
    def __init__(self, rows, materials, light=(-0.62, -0.78), grain=0.13, shiny=None, seed=0, flat=''):
        """rows: 16 strings of 16 chars, '.' = empty, any other char = a key of `materials` (a MATERIALS name or a
        ramp() list). `shiny`: chars that get a glint (default: those whose material is in SHINY). `flat`: chars shaded
        as a flat plate (labels, pages) with only the edge and grain treatment."""
        assert len(rows) == 16 and all(len(r) == 16 for r in rows), 'a sprite is 16 rows of 16 characters'
        self.rows = rows
        self.mat = {k: (MATERIALS[v] if isinstance(v, str) else v) for k, v in materials.items()}
        names = {k: v for k, v in materials.items() if isinstance(v, str)}
        self.shiny = set(shiny) if shiny is not None else {k for k, v in names.items() if v in SHINY}
        self.flat = set(flat)
        self.light = light; self.grain = grain; self.seed = seed
        self.px = [(0, 0, 0, 0)] * 256
        self._shade()

    def _at(self, x, y):
        return self.rows[y][x] if 0 <= x < 16 and 0 <= y < 16 else '.'

    def _depth(self, same_material):
        """Chamfer distance from each filled pixel to the nearest pixel outside (the silhouette, or its own material
        region when same_material): the 'height' that rounds the form."""
        INF = 99.0
        d = {}
        for y in range(16):
            for x in range(16):
                c = self._at(x, y)
                if c == '.':
                    continue
                out = any(self._at(x + dx, y + dy) == '.' or (same_material and self._at(x + dx, y + dy) != c)
                          for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
                d[(x, y)] = 1.0 if out else INF
        for _ in range(8):
            for p in list(d):
                best = d[p]
                for dx, dy, w in ((1, 0, 1), (-1, 0, 1), (0, 1, 1), (0, -1, 1), (1, 1, 1.41), (-1, 1, 1.41), (1, -1, 1.41), (-1, -1, 1.41)):
                    q = (p[0] + dx, p[1] + dy)
                    if q in d and d[q] + w < best:
                        best = d[q] + w
                d[p] = best
        return d

    def _shade(self):
        sil = self._depth(False)        # silhouette depth: the outline and the overall roundness
        reg = self._depth(True)         # per-material depth: seams between materials read as shallow grooves
        lx, ly = self.light
        best = {}                       # per shiny char: the most lit pixel, for the glint
        for (x, y), ds in sil.items():
            c = self._at(x, y); r = self.mat[c]
            h = lambda px_, py_: min(sil.get((px_, py_), 0.0), 0.6 + reg.get((px_, py_), 0.0), 3.2)
            gx = h(x + 1, y) - h(x - 1, y); gy = h(x, y + 1) - h(x, y - 1)
            lit = -(gx * lx + gy * ly) * 0.9 + (h(x, y) - 1.6) * 0.22       # facing the light, plus a little bulge
            if c in self.flat:
                lit = -(x * lx + y * ly) * 0.03
            # grain in small clusters (two-pixel cells plus a little per-pixel), so it reads as surface, not speckle
            lit += ((_noise(x // 2, (y + x // 2) // 2, self.seed) - 0.5) * 1.5 + (_noise(x, y, self.seed) - 0.5) * 0.5) * 2 * self.grain
            i = 3 + (2 if lit > 1.15 else 1 if lit > 0.42 else 0 if lit > -0.42 else -1 if lit > -1.15 else -2)
            edge = ds <= 1.0
            if edge:
                # selective outline: the material's own dark tones; the side facing the light is one tone lighter,
                # and thin parts (one pixel wide) are not swallowed by outline
                open_lit = self._at(x - 1, y) == '.' or self._at(x, y - 1) == '.'
                open_dark = self._at(x + 1, y) == '.' or self._at(x, y + 1) == '.'
                i = 0 if open_dark and not open_lit else (2 if open_lit and not open_dark else 1)
                if open_lit and not open_dark and _noise(x, y, self.seed + 7) > 0.72:
                    i = 3
            self.px[y * 16 + x] = r[max(0, min(TONES - 1, i))]
            if c in self.shiny and not edge and lit > best.get(c, (-9, None))[0]:
                best[c] = (lit, (x, y))
        for c, (_, p) in best.items():
            self.px[p[1] * 16 + p[0]] = self.mat[c][5]

    def detail(self, x, y, colour):
        """One hand-placed pixel (an eye, a rune, a glint). Take the colour from tone(), not a bare hex."""
        if 0 <= x < 16 and 0 <= y < 16:
            self.px[y * 16 + x] = colour
        return self

    def details(self, rows, colours):
        """Overlay rows of characters ('.' = keep) with colours {char: tone(...)}."""
        for y, row in enumerate(rows):
            for x, ch in enumerate(row):
                if ch != '.':
                    self.detail(x, y, colours[ch])
        return self

    def halo(self, material, alpha=96, reach=1):
        """A soft glow around the silhouette: empty pixels within `reach` of a filled one take the material's light
        tone at a falling alpha (for things that are light: motes, sparks). Call after details."""
        lit = tone(material, 4)
        for y in range(16):
            for x in range(16):
                if self.px[y * 16 + x][3]:
                    continue
                d = min((abs(dx) + abs(dy) for dx in range(-reach, reach + 1) for dy in range(-reach, reach + 1)
                         if 0 < abs(dx) + abs(dy) <= reach and self._at(x + dx, y + dy) != '.'), default=0)
                if d:
                    self.px[y * 16 + x] = lit[:3] + (alpha // d,)
        return self

    def save(self, path):
        write_png(path, 16, 16, self.px)
        return self


def strip(frames, path):
    """Stack Sprites into a vertical animation strip (write the .mcmeta yourself)."""
    px = []
    for f in frames:
        px += f.px
    write_png(path, 16, 16 * len(frames), px)
