# <Project>: workspace rules

Keep this file short: it is loaded into every session and every subagent, on every call. Everything that is not
needed on arrival goes behind a key.

## Which role are you?

| You are | When | Read next | You never |
|---|---|---|---|
| Chief | the human's main session; told no role | `ctx.py get ledger:<section>` for what is open | implement in a module; read bulk |
| Module executive | your first message names the module | `ctx.py get state:<module>` | edit outside your module; write the bulk of the code |
| Builder, scout, answerer | you were spawned with a brief | your brief or its packet | take design decisions; commit |

## Working with the human

- **Decisions are theirs.** Design, scope, a change from the original's behaviour, a licence reading, a release: put
  the question to them with your recommendation first, and the options after it. Collect questions on one page per
  round. For small mechanical calls, decide, and say what you assumed.
- **They test in game.** Build the jar, install it (`/deploy-to-pack`), and list what to test. Never claim something
  works in game until they say so. Every manual check goes in a QA list, written when the work is done.
- **Push back** when a request would be slower or worse than an alternative. They want that.
- **Commit only when they approve**, and only what the approval names.
- Anything private (name, email, machine paths, account names) stays out of the repository, the logs you paste and
  anything published.

## Where things are

Paths live in `workspace.config.json` (copy of `workspace.config.example.json`); read them from there, do not hard-code.

| What | Where |
|---|---|
| The game instance you test in | `gameInstanceDir` (mods folder: `modsDir`) |
| Old jars moved out by a deploy | `archiveDir` |
| Test and harness working folders | `runDirs` |
| Your mods, one Gradle project each | `mods/<mod>` (start from `mods/example-mod`) |
| Other mods' jars and their decompiled source | `reference/jars`, `reference/src` (`reference/README.md`) |
| Design records, decisions, playbooks, ledger | `docs/` |
| Tools | `tools/` |

## Getting context

`python tools/ctx/ctx.py get <key> [<key> ...]` prints exactly those entries; `find <term>` lists matching keys;
`keys <key>` lists a document's sections. Look a thing up before you grep for it.

| Key | What |
|---|---|
| `ledger:<section>` | The project ledger |
| `state:<module>` | A module's checkpoint: released, uncommitted, now, next, open decisions |
| `design:<name>#<section>`, `dec:<name>` | Design records and the human's decisions |
| `api:<section>` | Verified facts about the framework or host mod we build against |
| `src:<alias>:<Class>[.<member>]` | Decompiled source by class or member, with line numbers |
| `play:<name>` | Playbooks (`add-item`, `add-block-entity`, `add-entity`, `add-payload`, `add-gametest`, `add-recipe`) |
| `rule:<name>` | Standing rules (`rule:licences` is the licence tier guide) |

A fact you verify (a signature, a behaviour) goes back into the store: write the section to a scratch file and run
`ctx.py put api:<slug> <file>`.

## Building

- JDK 21, NeoForge 21.1.265, ModDevGradle 2.0.136, Gradle 8.14.3 (the wrapper is in each mod).
- In a mod folder: `.\gradlew build > build.log 2>&1`, then read `build.log`. The jar is in `build\libs\`. The first
  build downloads NeoForge and takes a few minutes.
- Third-party jars you compile against go in the mod's `libs\` (git-ignored; see its `libs/README.md`). Never commit
  or ship them.
- Generated data (recipes, models, language, tags) comes from a script in the mod's `tools\`: change the generator,
  re-run it from the mod root, never edit the output.
- Headless tests: `.\gradlew runGameTestServer > gametest.log 2>&1`. Run them after every build; a jar that does not
  load must not be the newest file in `build\libs`.

## Shell pitfalls (each cost real agent time)

- **No heredocs on Windows Git Bash for anything with quotes or apostrophes** (`python - <<'EOF'`, `cat > f <<'EOF'`):
  they fail with "unexpected EOF". Write the script or file with the file-writing tool, then run it by path.
- **Never pipe a Gradle build into `tail`, `grep` or `head`.** The Gradle daemon the build starts inherits the pipe and
  keeps it open, so the command hangs until its timeout even though the jar is built. Redirect to a log file
  (`> build.log 2>&1`), then read the log.
- **Read big files by range** (offset and limit) or search for the symbol first; do not read a 20,000-character file
  to change three lines.
- **Never search the whole disk** (`find /`, `dir /s C:\`). Everything you need is in the workspace or the Gradle cache.
- **Do not stop the Gradle daemon** (`gradlew --stop`) on a machine other sessions may be using.
- Run Python tools with `python -I` (isolated mode) so a stray file in the current folder is never imported.

## Reading other mods' code

Most mods are not open source. Decompile their jars into `reference/src/` with `tools/decompile.ps1`. **Verify every
signature in the decompiled source before you write a call to it**; never rely on memory or on a similar-looking API.
Write the verified fact (class, member, what it does) into `docs/api-notes.md`, so the next worker does not repeat it.

## Licences

Every port starts with the licence of the original; see `docs/LICENCES.md` (`ctx.py get rule:licences`) for the three
tiers. Short form: permissive, adapt with credit; share-alike or non-commercial, credit and keep the terms; no
derivatives or all rights reserved, mechanics only with original code and art. Where statements disagree take the
strictest. Credit every adapted source in `CREDITS.md`. Never commit a third-party jar or decompiled code.

## Conventions

- Each mod keeps `README.md`, `docs/PORT_STATUS.md` (or `CHANGELOG.md`), `CREDITS.md` and its own `CLAUDE.md` current.
  Update the status doc at the end of every phase, with a "needs in-game testing" list.
- Bump `mod_version` in `gradle.properties` for every jar the human will install, and say which old jar to remove.
- Prefer data (datapack JSON, tags, data maps) over code, and events over mixins. A mixin needs a reason written next
  to it and `defaultRequire: 1` or an explicit optional marker.
- No per-tick work for idle content: a ticker returns on its first line when idle; cache derived data; never block
  the render thread. No client classes in common code.
- A value that waits on a human answer goes in one named constant marked `PROVISIONAL(<question id>)`.
- Before a mod repository's first push, check its history for restricted files and make a clean clone to push from.

## Rules everyone keeps

1. Design decisions are the human's. Collect them on one page per round; keep working on what does not depend on them.
2. Briefs are key lists, packed with `ctx.py pack`. Reports are at most 150 words; detail goes into a notes file.
3. One builder per module at a time; one part of a step per builder.
4. An executive writes `state:<module>` at every step end and is then cleared. The chief is cleared after each batch.
5. Questions of fact go to the store, then to a fresh `answerer`. Never wake a large session for a lookup.
6. No timers and no keep-alive messages. Finish, pull from the queue (`ctx.py queue next`), or stop.
7. Commit only on the human's approval.
8. Anything that would make a port behave differently from the original is a design choice: stop and report it.
