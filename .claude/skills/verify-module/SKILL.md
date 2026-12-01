---
name: verify-module
description: Check a mod in the workspace before handing a build to the human. Regenerates data, validates JSON, compiles, runs tests and checks licences, credits and docs. Use before every build the human will install.
---

# Verify a module

Run from the module root (`mods/<module>`). Stop and report at the first failure; do not skip a step to save time.

1. **Regenerate data.** If the module has generators in `tools/`, run its entry point (usually
   `python -I tools/gen_all.py`). Then `git diff --stat`: only the files you expected may have changed. A surprise
   diff means a generator is nondeterministic or someone hand-edited generated output; find out which.
2. **Validate JSON.** Every file under `src/main/resources` must parse. Write a tiny script (a heredoc with quotes
   fails on Windows Git Bash) that walks the folder with `json.load` and prints the first bad file and its error.
   Also check for a trailing comma, a BOM, and duplicate keys (a language file with a repeated key silently loses one).
3. **Cross-check ids.** Everything that names something must point at something that exists: recipe results and
   ingredients, tag members, loot table items, model parents and textures, language keys for every registered item,
   block and entity. After a rename, grep for the old id. A GameTest that walks the registries and the datapack
   (`docs/playbooks/add-gametest.md`) does this faster than a person.
4. **Compile and build.** `.\gradlew build > build.log 2>&1`, then read `build.log` (never pipe Gradle into
   `tail`, `grep` or `head`: the daemon keeps the pipe open and the call hangs). New warnings about mixins, missing
   mods, deprecated API or unchecked casts are failures to explain, not noise.
5. **Run the tests.** The GameTest batch for this module must report a pass, with a test for each new behaviour. The
   jar you just built must load: a jar that does not load must not stay the newest file in `build/libs`.
6. **API check.** For every call into another mod added since the last build, confirm the signature in the decompiled
   source (`reference/src/`) and make sure it is in the verified-facts file. Never trust a remembered signature.
7. **Licences and credits.** No third-party jar, decompiled code or restricted art in the repository (`git status`,
   `git ls-files libs`: only the README may be tracked there). Everything adapted from a permissively licensed
   original is named in `CREDITS.md` with its licence, the files it touches, and whether each asset is altered.
   Anything from a tier C source is mechanics only. See `docs/LICENCES.md`. Run the asset audit if the kit has one.
8. **Docs current.** `mod_version` bumped for every jar the human will install; `docs/PORT_STATUS.md` (or
   `CHANGELOG.md`) updated with a "needs in-game testing" list; the module's `README.md` and `CLAUDE.md` still true.

Report what ran and what did not. "Compiles" is not "works"; never say a feature works in game, only that the
checks above passed.
