# The workflow

## Principles

1. **Context lives in a keyed store on disk, not in a session.** A session is disposable; the store is the memory.
2. **Compression means references.** Messages carry keys and deltas, never copied content and never a private code:
   a dense encoding saves few tokens and adds misreadings, a pointer saves the whole entry.
3. **Workers are stateless and defined per model.** Each is spawned for one task with a packet, and ends.
4. **Wake-ups are events.** A worker pulls its next item when it finishes one; an empty queue means stop. No timers
   and no keep-alive messages: an idle agent costs nothing, a ping costs a full read of its context.
5. **A message costs the receiver's context.** Questions go to the store first, then to a small answerer, then to the
   executive or the chief in batches.
6. **The gates stay.** Automated tests, review of risky changes, and the human's design decisions.

## Keys

The sources stay your existing Markdown and code. `ctx.config.json` maps namespaces to them; `ctx.py` reads them live.

| Key | Resolves to | Config |
|---|---|---|
| `<ns>:<section>` | One section of a single document (`api:auth-tokens`) | `"docs": {"api": "docs/api-notes.md"}` |
| `<ns>:<name>[#<section>]` | One file of a family, or one section of it (`design:billing#refunds`) | `"docs": {"design": "docs/design/{}.md"}` |
| `rule:<name>[#<section>]` | A standing-rules file | `"rules": {"workflow": "docs/WORKFLOW.md"}` |
| `src:<alias>:<Class>[.<member>]` | A class, or one method with line numbers | `"source_root"`, `"sources": {"core": "core/src/main/java"}` |
| `<shortcut>:<Class>[.<member>]` | The same, for a source you look up constantly | `"source_shortcuts": {"host": "framework"}` |

A section's key is its heading, lower-cased, with anything in parentheses dropped and other characters turned into
`-`. `ctx.py keys <key>` lists the section keys of a document; `find <term>` searches every declared document and the
class index. An entry above 12,000 characters prints its section list instead of its body unless you add `--full`.

Namespaces worth having: the project ledger, one state file per module or workstream, design and decision records,
briefs, notes, playbooks, verified facts about the framework you build against, and the reference sources.

Writing back: a worker that verifies a new fact writes the section to a scratch file and runs
`ctx.py put <key> <file>`, so the next worker gets it by key.

## Roles

| Role | Model tier | Form | Holds | Does |
|---|---|---|---|---|
| Chief | Your strongest model | The human's one session | The ledger, open decisions, the queue | Talks with the human, decides across modules, writes briefs as key lists, reviews results |
| Module executive | A strong model | One session per module with open work | That module's state entry and the current step | Designs, puts decisions to the human, briefs builders, verifies, releases |
| Builder | A mid-tier model | Agent definition, spawned per brief | Its packet | Code, tests, builds; reports gaps; takes no design decisions |
| Scout | A small model | Agent definition, spawned per question set | Its packet | Read-only fact finding: anchors, signatures, log triage |
| Answerer | A small model | Agent definition, spawned fresh | The question and `ctx.py` | Answers a worker's question of fact; escalates choices |

An agent definition (`.claude/agents/<role>.md`) fixes the model, a short tool allowlist and the role's standing rules.
It is part of the system prompt, so it survives compaction and needs no first read, and the allowlist removes the
tool definitions the role never uses from every one of its calls.

Keep executives per module, not per model. A session's value is the context it holds, and that context is
module-specific; one session serving every module either mixes them or works them one at a time.

## Context limits

| Who | Limit | How |
|---|---|---|
| Chief | Cleared after each batch of work it launches | It never reads bulk: results come as a short report plus keys |
| Module executive | Cleared at every step end | It writes its state entry first and resumes from it |
| Builder | A fresh spawn per part of a step | Its notes file carries the hand-over. Do not chain a builder through several briefs |
| Scout, answerer | One task | Ends with its output |

Clearing at step end holds a limit without anyone measuring a context. Set the harness's auto-compaction threshold as
a backstop, as low as it allows.

## The work queue

One JSON file, edited only through `ctx.py queue`.

| Field | Meaning |
|---|---|
| `id`, `module`, `tier` | What it is, where, and which role takes it |
| `keys` | The packet: every key the worker needs |
| `done_when` | The acceptance check |
| `needs` | Ids that must be done first |
| `status`, `claimed_by` | open, claimed, done, blocked |
| `approved` | Who put it there: a decision id, or the executive for mechanical work |

Rules:
1. **Pull at task end.** A worker that finishes runs `queue next` in the same turn and takes the item if there is
   one; otherwise it reports and ends.
2. **Higher tiers fill it.** A worker may add only a follow-up of its own task, marked for approval.
3. **One builder per module at a time** (`queue next` enforces it); modules run in parallel.
4. **Nothing enters with an open decision.**
5. **Standing low-priority items need a machine acceptance check**, or the queue fills with work nobody reviews.

## Messages between agents

1. **Briefs are key lists.** The executive writes the task, the keys and `done_when`; `ctx.py pack <brief>` builds
   the packet. A brief that copies content the store holds is not ready.
2. **Reports are short** (about 150 words): status, test counts, keys written, what needs a decision. Detail goes
   into a notes file.
3. **Questions, in order:** `ctx.py find` and `get` (no model woken); a fresh answerer; then the executive or the
   chief, collected into one message per step.
4. **Corrections** go to a worker that is still small, or into the store as a rule or playbook entry for the next
   fresh worker. Do not send a correction into a session far above its limit: clear it first.
5. **The human's decisions** are collected on one page per design round and asked together, with work that does not
   depend on them already running.

## Measuring

`python tools/usage.py --agents` prints, per session and per subagent: calls, average and peak context per call,
first-call size and tokens processed. Watch:

- **average context per call** for executives and builders (it should fall and stay down);
- **first-call size** for subagents (the effect of the tool allowlist);
- any single subagent with a three-digit call count.

Compare one step before and one after, and remember the steps differ in size.

## Risks

- **A packet that is too thin** makes a builder guess. The acceptance check, the answerer and a rule that any
  deviation from the specification is reported, not decided, keep this in check.
- **A strong model as chief is expensive per call.** It stays affordable only while it is thin: no bulk reads,
  cleared often. Measure its own tokens.
- **Queue work nobody reviews.** Limit standing items to work with a machine check.
