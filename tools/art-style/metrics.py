"""Style statistics of one 16x16 sprite (first frame of a strip). Numbers only: nothing here stores or copies pixels."""
import colorsys
import math
import statistics

KEYS = ('cover', 'colours', 'dark_edge', 'edge_onecol', 'hue_shift', 'light_x', 'light_y', 'symmetry', 'diagonal',
        'grain', 'contrast', 'sat')


def lum(c):
    return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]


def metrics(w, h, px):
    """None for anything that is not a 16-wide sprite with a readable silhouette."""
    if w != 16 or h < 16:
        return None
    px = px[:256]
    op = {(i % 16, i // 16): c for i, c in enumerate(px) if c[3] >= 128}
    n = len(op)
    if n < 20:
        return None
    edge = {p for p in op if any((p[0] + dx, p[1] + dy) not in op for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))}
    inner = [p for p in op if p not in edge]
    if len(inner) < 6:
        return None
    li = [lum(op[p]) for p in inner]; le = [lum(op[p]) for p in edge]
    mi = statistics.mean(li)
    # outline: share of edge pixels clearly darker than the interior, and how much of the edge is one single colour
    dark_edge = sum(1 for v in le if v < 0.6 * mi) / len(le)
    ecols = {}
    for p in edge:
        ecols[op[p][:3]] = ecols.get(op[p][:3], 0) + 1
    edge_onecol = max(ecols.values()) / len(edge)

    def hue(ps):
        xs = ys = 0.0; k = 0
        for p in ps:
            hh, s, v = colorsys.rgb_to_hsv(*[c / 255 for c in op[p][:3]])
            if s > 0.15 and v > 0.1:
                xs += math.cos(hh * 2 * math.pi) * s; ys += math.sin(hh * 2 * math.pi) * s; k += 1
        return (math.degrees(math.atan2(ys, xs)) % 360) if k >= 2 else None
    srt = sorted(op, key=lambda p: lum(op[p])); t = max(2, len(srt) // 3)
    hd, hl = hue(srt[:t]), hue(srt[-t:])
    hue_shift = abs((hl - hd + 180) % 360 - 180) if hd is not None and hl is not None else None
    cx = statistics.mean(p[0] for p in inner); cy = statistics.mean(p[1] for p in inner)
    tot = sum(li) or 1
    light_x = sum(p[0] * lum(op[p]) for p in inner) / tot - cx
    light_y = sum(p[1] * lum(op[p]) for p in inner) / tot - cy
    xs = [p[0] for p in op]; mid = min(xs) + max(xs)
    symmetry = sum(1 for p in op if (mid - p[0], p[1]) in op) / n
    mx = statistics.mean(p[0] for p in op); my = statistics.mean(p[1] for p in op)
    sxy = sum((p[0] - mx) * (p[1] - my) for p in op)
    sxx = sum((p[0] - mx) ** 2 for p in op); syy = sum((p[1] - my) ** 2 for p in op)
    diagonal = abs(sxy / math.sqrt(sxx * syy)) if sxx and syy else 0
    ins = set(inner)
    steps = [abs(lum(op[p]) - lum(op[(p[0] + 1, p[1])])) for p in inner if (p[0] + 1, p[1]) in ins]
    rng = (max(li) - min(li)) or 1
    grain = statistics.mean(steps) / rng if steps else 0
    sat = statistics.mean(colorsys.rgb_to_hsv(*[c / 255 for c in op[p][:3]])[1] for p in inner)
    return dict(cover=n / 256, colours=len({c[:3] for c in op.values()}), dark_edge=dark_edge, edge_onecol=edge_onecol,
                hue_shift=hue_shift, light_x=light_x, light_y=light_y, symmetry=symmetry, diagonal=diagonal,
                grain=grain, contrast=rng / 255, sat=sat)
