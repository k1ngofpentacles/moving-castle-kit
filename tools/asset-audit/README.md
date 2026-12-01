# Asset audit

Checks that every texture, sound and model in your mods is free to publish: it looks for identical or edited copies of
art you may not redistribute. Standard library only. Run from the kit folder.

## Configure (`assetAudit` in `workspace.config.json`)

```json
"assetAudit": {
  "sources": [
    {"path": "reference/unpacked/some-free-mod", "licence": "free", "credit": "Some Mod, MIT, by its author"},
    {"path": "reference/unpacked/some-other-mod", "licence": "restricted", "credit": ""}
  ],
  "freeMods": ["some-free-mod-", {"match": "other-free-mod", "credit": "Other Mod, CC BY 4.0"}],
  "skipJars": ["example-mod-"],
  "vanillaJar": "",
  "privatePaths": ["(^|/)notes/"]
}
```

- `sources`: folders of unpacked jars, or jars. `licence` is `free`, `restricted` or `unknown` (the last two both count
  as restricted). `credit` is the line you must publish for a free match. **A written permission from an author is
  entered as a `free` source with its credit line**; keep the permission itself in your own records.
- Every jar in `modsDir` is indexed too, as restricted, unless `freeMods` names it (a file-name substring, or an object
  with the credit line). The licence a jar declares in `neoforge.mods.toml` is printed beside it, for you to check
  against the project's own LICENSE file; the audit never trusts it. `skipJars` lists your own jars (file-name
  prefixes) so they are not compared with themselves.
- The vanilla client jar is found in the Gradle cache (build the template mod once) and indexed as restricted;
  `vanillaJar` overrides the search.
- With nothing configured the audit still runs, against vanilla art only, and prints what it indexed.

## Tools

- `python -I tools/asset-audit/audit.py [module-dir ...]`: audits the given module folders, or every folder under
  `mods/`. Matching is by file hash, decoded-pixel hash (so re-saved copies match) and silhouette. Per file:
  - **OWN**: matches nothing. **FREE**: identical only to free art: credit it. **CHECK**: identical to restricted or
    unknown-licence art; a copy that also exists in a free source still counts, since a free mod cannot relicense what
    it took from someone else.
  - **DERIVED**: same silhouette as restricted art and matching shading (luminance correlation 0.8 or more, or 30% or
    more identical pixels): a recolour or edit. **SHAPE**: outline only (shared templates such as bottles or eggs): fine.
  - Animation `.mcmeta` files under 400 bytes are skipped (timing only). Indexing takes a minute or more for big
    sources: the pixel decode is plain Python.
- `python -I tools/asset-audit/pack_licences.py [mods-dir]`: the licence each jar declares, with its texture count.
- `powershell -ExecutionPolicy Bypass -File tools/asset-audit/sheet.ps1 <list.txt> <out.png> [-Cell 96]`: contact sheet
  of images (rows of `a|b|c` paths) for reviewing replacements.
- `python -I tools/asset-audit/clean_history.py <repo> --scan | <out-dir>`: before a repo's first push. Scans every image
  blob ever committed, and, with an output folder, clones the repo there, removes the flagged blobs and every path
  matching `privatePaths` from all commits of the clone (messages and the final tree otherwise unchanged), and rescans.
  Your working repo keeps its history; push from the clone when you decide to publish. `privatePaths` is empty by
  default, so nothing but flagged art is removed and the kit's own `.claude/` is left alone. A flagged file still in
  `HEAD` is removed from the clone's `HEAD` too: compare the two trees and restore it (replaced art) in one commit.
- `python -I tools/asset-audit/replay.py <clean-clone> <publish-clone> [keep-path ...] [--ignore PATH]`: after a
  history has been published, replays newer commits of the clean clone onto it without rewriting what is public.

Run the audit before every publish and after adding art.
