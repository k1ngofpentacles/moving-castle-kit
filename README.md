# Keyed-context workflow for LLM coding agents

A small set of tools, agent definitions and rules for running a multi-agent coding project in Claude Code without
paying to re-read the same context on every call. It came out of a usage audit of a real multi-module project and is
shared as-is: adapt it, do not treat it as a framework.

**Here to evaluate it?** Start with `docs/EVALUATE.md` (exact commands, what passing looks like) and
`docs/ARCHITECTURE.md` (how the project is run, what each test layer can and cannot judge, known weaknesses). The
project's own GameTest suite is in `suites/moving-castle`.

**Looking for the mods to play?** This repository is tooling. Players use the latest stable Release of each mod, on
its own repository's Releases page (listed in `suites/moving-castle/README.md`); every `main` branch is development.

## Start a mod

Prerequisites: Windows, JDK 21 (`JAVA_HOME` set), Python 3, git; optional `gh` and ffmpeg.

1. `powershell -ExecutionPolicy Bypass -File setup-workspace.ps1 -Check` reports what is missing and what it would
   create. Copy `workspace.config.example.json` to `workspace.config.json` first and set your paths in it (game
   instance, archive and run folders). Run it without `-Check` to create the folders and `git init` the projects.
2. Copy `mods/example-mod` to `mods/<your-mod>` and rename it as its `README.md` says (all names live in
   `gradle.properties`, plus the package folders).
3. In the new folder: `.\gradlew build > build.log 2>&1`. The jar lands in `build\libs\`.
4. To read other mods' code, put their jars in `reference/jars` and run `tools\decompile.ps1` (downloads Vineflower on
   first use; see `reference/README.md`).

## The finding it is built on

An audit of 140 sessions and 326 subagents over seven working days showed:

| Finding | Number |
|---|---|
| Spend that was re-reading existing context on each call | about 70-80% |
| Tokens spent in calls above 250k context | about half |
| Fixed start-up context (system prompt, tool definitions) times calls | about 30% of all tokens |
| Largest single builder subagent | 299 calls at 469k average context: 140M tokens |
| Cold re-writes after a cache expiry | negligible |

An agent holds nothing between turns. Every call processes its whole context again, so cost is roughly
**(context held) x (number of calls)**. Long-lived sessions and long-lived subagents are the expensive thing; document
size and cold starts are not. Three consequences:

- An idle agent costs nothing. A keep-alive message costs a full read of the receiver's context.
- A ten-word question to an agent holding 300k costs 300k tokens of reading.
- A subagent that inherits every tool definition pays for them on every call.

## What is in here

| Path | What |
|---|---|
| `tools/ctx/ctx.py` | The context store: `get` one entry by key, `find` keys, `pack` a brief with everything it names, `put` a fact back, and a work `queue` |
| `ctx.config.json` | Declares your namespaces: which files and source folders the keys point at |
| `tools/pack-test/` | Headless GameTest runner: loads your built jars and their dependencies, checks datapack references, runs your GameTests, prints `RESULT: PASS\|FAIL`. Configured in the `packTest` section of `workspace.config.json`; one sample test for the template mod (skill `pack-test`) |
| `suites/` | Whole GameTest suites the runner can compile in place of its sample: test sources plus a manifest of the mods they need, never a jar. `suites/moving-castle` is the suite of the project this kit came from (`suites/README.md`) |
| `tools/render-harness/` | Client harness: opens a real game client, creates a superflat world, plays scripted scenes (commands, camera, player pose, held items, entities, frame recording) and screenshots each into the run dir, then quits. One sample scene for the template mod; scene format in `scenes/README.md` (skill `render-harness`). Opens a window |
| `tools/reference-harness/` | The same idea for a port's source: a Forge 1.7.10 client (RetroFuturaGradle, Java 8) that loads the original release jars **you supply** (the kit ships none), plays the same JSON scenes and screenshots them, to put beside the render harness's shots. Runs vanilla Forge 1.7.10 when no jars are configured; one sample scene; `referenceHarness` section of `workspace.config.json` (skill `reference-harness`). Opens a window; its screenshots are local comparison material, never to be published |
| `tools/qa-quests/` | QA quest generator: specs (`specs/*.json`, one sample for the template mod) become FTB Quests chapters (steps, expectations, a checkmark per check, PASS/FAIL from the GameTest run, screenshot names) and a `qa_staging` datapack whose functions build a fresh test pad, give the kit and build the setup on one click; `export_beta.py` writes Markdown checklists, GitHub issue forms and a zip for beta testers. `run.py --qa` checks every spec and parses every staging function headless. `qaQuests` section of `workspace.config.json` (skill `qa-quests`) |
| `tools/structures/nbt.py` | Reads, writes and authors vanilla structure `.nbt` files (structure blocks, GameTest templates, Create schematics): `show`, `empty`, `build` from a text layout (skill `structures`) |
| `tools/asset-audit/` | Checks your textures, sounds and models against reference art you list in `assetAudit` (plus the jars in `modsDir` and the vanilla client jar): OWN, FREE, CHECK, DERIVED, SHAPE. Also `clean_history.py` (a clean clone with no restricted art in its history, before a first push), `replay.py`, `pack_licences.py`, `sheet.ps1` |
| `tools/art-style/` | 16x16 item art: `build_profile.py` measures the art your mod should sit beside into a profile, `artkit.py` draws shaded sprites, `lint.py` checks them against the profile, `sheet.py` puts them beside reference sprites. The kit ships no profile |
| `tools/img.ps1` | Image helper (PowerShell, no extra software): `crop` and zoom, `pair` side by side, `pairs` for every screenshot name shared by the render and reference harness, `info` |
| `tools/usage.py` | Per-session and per-subagent token report from Claude Code transcripts, so you can measure before and after |
| `.claude/agents/` | `builder`, `scout`, `answerer`: stateless workers with a fixed model, a short tool allowlist and their rules built in |
| `tools/hooks/` | `require_model.py` (refuse a spawn that names no model) and `no_heredoc.py`, with a settings example |
| `docs/WORKFLOW.md` | The design: principles, roles, context limits, queue, message rules, how to measure |
| `docs/ARCHITECTURE.md`, `docs/EVALUATE.md` | For someone judging the set-up: how the project is really run, what each test layer can and cannot judge, measured cost, known weaknesses; and the exact commands to run it from a clean copy with what a passing result looks like |
| `templates/` | A root `CLAUDE.md` for a mod workspace (roles, shell pitfalls, licences, conventions, key scheme), a lane file and a brief |
| `.claude/skills/` | `port-legacy-content` (porting from 1.7.10 / 1.12 and onto a host mod), `verify-module`, `deploy-to-pack`, `pack-test`, `render-harness`, `reference-harness`, `qa-quests`, `structures` |
| `docs/playbooks/` | `add-item`, `add-block-entity`, `add-entity`, `add-payload`, `add-gametest`, `add-recipe` for NeoForge 1.21.1 (keys `play:<name>`) |
| `docs/LICENCES.md` | Licence tiers for porting and adapting mods, how to check a licence, permission, credits (key `rule:licences`) |
| `docs/examples/` | A worked example: one small item of a real add-on port, from licence check to QA check |

## The design in six lines

1. **Context lives on disk behind keys, not in a session.** Sessions are disposable.
2. **Messages carry keys and deltas**, not copied content. A script expands a brief's keys into the worker's packet.
3. **Workers are stateless and defined per model.** One task, one packet, then they end.
4. **Wake-ups are events.** A worker pulls its next queue item when it finishes; an empty queue means stop. No timers.
5. **Questions go to the store first**, then to a small fresh answerer, then upward in batches.
6. **Every existing gate stays.** Tests, reviews and the human's decisions are not what this removes.

## Early result

On the first step run this way, the builder's first call fell from 60k tokens to 17k, and the two builders for the step
used 2.1M and 7.4M tokens where the previous comparable builder used 54M. The steps were not the same size, so read
that as a direction, not a ratio. Measure your own with `tools/usage.py`.

## Setting it up

1. Copy `tools/`, `.claude/agents/` and `ctx.config.json` into your project. Python 3, standard library only.
2. Edit `ctx.config.json`: point each namespace at the files you already keep (see `docs/WORKFLOW.md`, "Keys").
3. Run `python tools/ctx/ctx.py index` if you declared source folders, then try `find` and `get` on something real.
4. Edit the three agent definitions: your build and test commands, your rules, your model names.
5. Put the key scheme and the `ctx.py` commands in your root `CLAUDE.md` and move everything else behind keys
   (`templates/CLAUDE.md`).
6. Optional: wire the hooks (`tools/hooks/settings.example.json`).
7. Run `python tools/usage.py --agents` before and after.

## Limits

- Written for Claude Code (subagents, agent definitions, hooks, transcripts). The ideas carry to other harnesses; the
  files do not.
- `usage.py` reads Claude Code's transcript files, an internal format that can change.
- Member lookup in `ctx.py` follows braces (Java, Kotlin, C#, JavaScript and similar).
- A packet that is too thin makes a worker guess. Keep an acceptance check on every task.

MIT licence.
