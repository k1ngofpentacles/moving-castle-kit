# Art style: kit, profile, lint, sheet

For 16x16 item sprites that should sit beside existing art (a host mod's, a family you are extending). Standard
library only; run from the kit folder. The method: **describe the object, draw it with the kit, lint it, put it on a
sheet beside neighbours of the same kind.** The tools measure habits (how many tones, how the outline is built, where
the light sits), not quality: a sprite can pass and still not read as the thing it is, and that is for your eyes.

## Licences first
The kit ships no profile and no reference art. You choose the art your mod should sit beside, and you may study only what
its licence lets you study. Measuring statistics from a jar copies nothing, but drawing a recolour or trace of art you may
not reuse is still a copy: the asset audit (`tools/asset-audit`) catches that. Same item type as something already in
the game (a plain ingot, a stick)? Reference the existing texture in your model and tint it; do not redraw it.

## Workflow for a new sprite
1. **Build a profile once** from the art the new sprites should sit beside:
   `python -I tools/art-style/build_profile.py <folder-of-16x16-pngs-or-a-jar>[#namespace] [LABEL=SOURCE ...]`
   It measures every 16-wide sprite (a jar's `assets/*/textures/item/`) into `profile.json` (path:
   `artStyle.profile` in `workspace.config.json`). Several sets combine into one range: for each measure the limits run
   from the lowest p10 to the highest p90, so give it both families when your art sits beside two.
2. **Describe the object** before drawing: what it is made of, how it was made, which way it is held. One line as the
   generator's comment. Tools and rods lie on the diagonal; lumps and jars sit three-quarter with a visible top;
   nothing is drawn flat front-on unless it is a plate or a page.
3. **Draw with `artkit.py`:** rows of characters for the shape, a named material per character (`MATERIALS`; add one
   when a new material appears so every sprite of it shares a ramp). `Sprite(...)` shades it: the ramp hue shifts
   (shadows cool, lights warm), light from the top left, a distance field rounds the form, each outline pixel takes a
   dark tone of its own material, a little grain breaks up flat fills. `detail()` places single pixels with
   `tone(material, i)`: no bare hex colours in sprite code. `demo.py` draws three sprites (into a temp folder) and lints them; it needs a profile (step 1) and passes best against one built from art of a similar range.
4. **Lint:** `python -I tools/art-style/lint.py mods/<your-mod> --only <name,...>` prints FAIL for a flat one-colour
   border or a tone count far outside the profile's range, warns on brightness-only ramps, flat fills and light from
   the wrong side, and ends with `VERDICT: OK` or `FAIL` (exit 1). `--write-baseline` records today's failures so art
   that predates the lint shows as OLD instead of failing; `--profile` and `--baseline` override the config.
5. **Sheet:** `python -I tools/art-style/sheet.py out.png ours.png [...] --ref <folder-or-jar> --names a,b` puts yours
   in row 1 and the named reference textures in row 2 (`--beside x.png,y.png` adds a third row of neighbours of yours),
   enlarged. Look at it at that size: same family? Does it read as what it is? The sheet shows other people's art, so
   keep it local.
6. Then the usual checks: a render-harness shot for held or worn items, and the asset audit before publishing.

## Files
- `build_profile.py`: measures reference sets into `profile.json`. `metrics.py` holds the measures (cover, colour
  count, dark and single-colour edge share, hue shift, light centroid, symmetry, grain, contrast, saturation).
- `artkit.py`: `ramp()`, `MATERIALS`, `tone()`, `Sprite`, `strip()` for animation strips. The base colours in
  `MATERIALS` were picked for the kit, not sampled from any mod.
- `lint.py`, `sheet.py`, `demo.py`, `pngio.py` (a tiny PNG reader and writer), `styleconfig.py` (reads `artStyle`).

## Configuration (`artStyle` in `workspace.config.json`)
`profile` (default `tools/art-style/profile.json`), `baseline` (default `tools/art-style/baseline.json`) and `reference`
(a default folder or jar for `sheet.py --ref`; empty by default).

## Limits
Only 16x16 item icons are linted. Block textures, entity skins, GUI art and animated effects are not: apply the same
habits by hand and review them on a sheet beside art of the same kind.
