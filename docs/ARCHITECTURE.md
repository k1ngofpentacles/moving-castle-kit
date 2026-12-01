# Architecture, for an evaluator

This describes how the project that produced this kit is actually run: who does what, where context lives, how work is
handed over, and which checks stand between a change and a player. It is written for someone (or some model) asked to
judge whether the set-up is sound. The last section lists what is weak. To run things, see `EVALUATE.md`.

The project is a group of seven NeoForge 1.21.1 mods (ports of older add-ons onto a closed host mod, plus a small
library) built by Claude Code sessions for one human, who decides design, tests in game and owns every release.

## 1. Roles and models

| Role | Model class | Lives for | Does | Never does |
|---|---|---|---|---|
| Human | - | - | Design decisions, in-game testing, approval of looks and motion, every push and release | - |
| Chief | largest | the human's main session | Routes work to lanes, keeps the project ledger, puts decisions to the human as question cards, reviews look and motion work | Implements in a module; reads bulk; signs off looks alone |
| Module executive ("lane") | large | one step of one module, then cleared | Splits a step into parts, writes briefs, reviews builder output against the original source, runs the tests, checkpoints | Edits outside its module; writes the bulk of the code |
| Builder | mid | one part of one step | Code, generators, tests, builds from a packet | Takes design decisions; commits |
| Scout | small | one question set | Read-only fact finding into one file | Edits anything else |
| Answerer | small | one question | Answers a fact from the store or the sources | Decides design |

Fixed by definition files (`.claude/agents/`): each worker type has a model, a short tool allowlist and its rules built
in. A hook (`tools/hooks/require_model.py`) refuses a spawn that names no model.

## 2. The context store

Everything a session needs is on disk behind keys; nothing is assumed to survive in a session.

- `python -I tools/ctx/ctx.py get <key> [<key> ...]` prints exactly those entries. `find <term>` lists keys, `keys <key>`
  lists a document's sections, `put` writes a fact back and re-indexes.
- Namespaces are declared in `ctx.config.json`: rules, per-module notes and state, design records, the human's
  decisions, briefs, builder notes, verified facts about the host mod's API, decompiled sources of the host mod and the
  original sources being ported (by class and member).
- The root instruction file loaded into every call holds only the role table, the key scheme, shell pitfalls, the
  licence table and a handful of conventions. Everything else is fetched by key.

## 3. Briefs and packets

A brief is a short file: the task, a list of keys, the acceptance check (`done_when`). `ctx.py pack <brief>` expands
the keys into a `.packet.md` that is the builder's whole starting context. One part of a step per builder; a fresh
builder per part. A question of fact goes to the store, then to a fresh answerer, never to a large session.

## 4. Lanes and checkpoints

One lane per module, so two writers never touch the same files. A lane keeps a checkpoint file (at most about 4,000
characters: state table, decisions taken, what is next). The executive rewrites it at every step end and is then
cleared; the next session resumes from the checkpoint and the keys it names. There are no timers and no keep-alive
messages: an idle agent costs nothing, a ping costs a full read of the receiver's context.

Shared test infrastructure is made safe for parallel lanes by giving each run its own run directory and its own Gradle
build directory (`run.py --run-dir`), and by never stopping Gradle daemons a lane did not start.

## 5. Test layers

| Layer | Tool | What it judges | What it cannot judge |
|---|---|---|---|
| Static pack checks | `tools/pack-test` (`PackChecks`) | Every recipe, loot table, tag, advancement and data map of the modules parses and names things that exist with the real dependency set loaded; every registered item and block has a name | Balance; whether the data is what the design wanted |
| GameTests | `tools/pack-test` (suite) | Server-side behaviour in a real server with the real mods: block entities, recipes run to completion, entity AI steps, capability and network handlers called directly, save and load | Anything client-side; timing under real load; a real player's input path (tests use fake players, which ignore teleports and some packets) |
| Render harness | `tools/render-harness` | Produces screenshots and frame sequences of scripted scenes in a real client: models, held and worn rendering, poses, particles | It produces images; a human or a model has to look. No automatic pass or fail |
| Reference harness | `tools/reference-harness` | The same scenes in a Forge 1.7.10 client with the original jars, for side-by-side comparison of a port | Shots are local comparison material and are never published |
| Research audit | project tool, not in the kit (host-specific) | The host mod's research trees: missing parents, cycles, unreachable entries, grid collisions, broken recipe gates, missing text | Whether the text reads well |
| Art lint | `tools/art-style` | New 16x16 sprites against a measured profile of the art they sit beside (palette size, ramps, outline, light direction) | Whether a sprite is good or recognisable |
| Asset audit | `tools/asset-audit` | Every texture, sound and model against listed reference art: own, free, derived, needs a check | Licence questions about code |
| Text-style lint | project skill, not in the kit (host-specific) | New in-game book text against the voice of the original author: person, tense, spelling, number style | Whether it is well written |
| QA quests | `tools/qa-quests` | Nothing by itself: it turns each player-facing feature into an in-game checklist entry with one-click staging, and shows next to each which GameTests cover it and whether they passed | It is the hand-over to the human for feel, motion, balance and multiplayer |

Order of use: a builder's part ends with a build and the tests the brief names; the executive runs the full suite
before a jar goes to the human; looks go through the harnesses and then to the human; what no tool can judge becomes a
QA quest.

### The GameTest runner in detail

`run.py` fills a run directory with the modules' jars and the dependency closure it reads from the jars' own metadata,
compiles the suite against them, starts a headless GameTest server, and prints one `RESULT: PASS|FAIL` line.

- **Batches**: `--batch <prefix>` runs the tests whose names start with a prefix; `--only` runs named tests. The static
  checks run in every invocation unless switched off.
- **Flaky handling**: tests that fail in a full run are run again alone, once. One that then passes is reported
  `FLAKY`, appended to `<run dir>/flaky.log`, and does not fail the run. This hides real order dependence; see section 7.
- **Log gate**: an `ERROR` line in the server log that names one of the modules fails the run even when every test
  passed.
- **`results.json`**: per test, status and the source file and line, for other tools (the QA generator reads it).
- **Missing mods**: the run stops before compiling and names each one with version, file, licence and source.

## 6. Measured cost

From `tools/usage.py` over the project's own transcripts. Token counts include cached reads, which dominate.

Before the keyed store (audit of 140 sessions and 326 subagents over seven working days):

| Finding | Number |
|---|---|
| Spend that was re-reading existing context on each call | about 70-80% |
| Tokens spent in calls above 250k context | about half |
| Largest single builder subagent | 299 calls at 469k average context: 140M tokens |
| Typical single builder for one step | 150-300 calls at 300-470k average context |

First step run under the current rules, against the two steps before it in the same module:

| Measure | Two steps earlier | Previous step (old rules) | First step, new rules | Target | Met |
|---|---|---|---|---|---|
| Executive average context per call | 272k | 221k | 196k | under 150k | no |
| Executive total tokens | 62.0M (two steps) | 30.3M | 25.2M | under 25M | about |
| Builder first-call size | 60k | 60k | 17k | under 40k | yes |
| Builder tokens, all parts | 83.6M (3 builders) | 54.0M (1 builder, 168 calls) | 10.8M (3 builders, 101 calls) | - | - |
| Builder average context per call | 255k-328k | 321k | 56k-134k | - | - |
| Step total | 145.6M | 84.3M | 36.0M | - | - |

The steps differ in size, so the totals show a direction, not a ratio. One step is one data point.

## 7. Known weaknesses

Stated plainly, because an evaluator will find them anyway.

1. **The tests are written by the same agents that write the code, from the same brief.** A misreading of the design
   lands in both and passes. The checks against this are the executive's review of each part against the original
   source and the human's in-game sweep; neither is automatic.
2. **Test names follow the project's phases, not features** (`Phase5bMinigameTests`, `BasesB4Tests`). Coverage per
   feature can only be read off the QA specs, which name their covering tests; there is no coverage measurement.
3. **Flaky tests are forgiven.** A test that fails in the full run and passes alone does not fail the run. That
   accepts interference between tests in one world instead of removing it. `flaky.log` keeps the counts.
4. **Server only.** GameTests see no rendering, no client prediction and no real input. Fake players ignore teleports
   and some payloads, so a few player-path checks assert less than their names suggest.
5. **Looks have no automatic verdict.** The harnesses produce images; judgement is a model's first read and then the
   human's. Motion and feel are checked by the human only.
6. **The suite runs against one set of third-party versions**: the ones in the manifest. Nothing tests a range.
7. **The executive's context is above target** (196k average against 150k). Its fixed start-up context alone is
   about 80k. The saving so far is on the builder side.
8. **One step of measurement.** The cost table compares steps of different size in one module.
9. **A thin packet makes a builder guess.** The acceptance check and the answerer limit this; they do not remove it.
   Builder-reported "deviations from the original" have been wrong often enough that the executive must verify each
   against the source before passing it on.
10. **One human is the only reviewer of design and of feel**, and tests in a single sweep late. Problems of feel are
    found late by construction.
11. **Single platform.** Everything is run on one Windows machine; the scripts are Python and PowerShell and have not
    been run on Linux or macOS. The client harnesses need a display.
12. **Not everything is in this kit.** The research audit and the text-style lint are specific to the host mod and
    stay in the project. One test class that reads the project's private QA files is left out of the published suite
    (named in the suite's README).
13. **Written for Claude Code.** Agent definitions, hooks and the transcript reader depend on its file formats.
