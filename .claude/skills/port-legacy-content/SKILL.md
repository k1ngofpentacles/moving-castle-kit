---
name: port-legacy-content
description: Procedure for porting content from an old Minecraft mod (1.7.10, 1.12 and similar) to NeoForge 1.21.1, including add-ons for a closed host mod. Use when starting or continuing a port phase.
---

# Port old-mod content to NeoForge 1.21.1

A port is a rewrite that keeps the original's behaviour. The old code tells you what the mod does; it is not a
file to convert. Work in phases small enough to finish and test (one system, or a few related items, at a time).

## 1. Licence first

Before reading a line of the original, settle what you may do with it (`docs/LICENCES.md`, `ctx.py get rule:licences`).

- Find the licence in three places: the jar's metadata, the source repository, the mod's download page. Where they
  disagree, take the strictest.
- Record the answer in the module's `CREDITS.md` and in the design note: tier, the exact licence, who decided, when.
- Tier A (permissive): you may adapt code, art and text, with credit and the licence's own conditions.
  Tier B (share-alike, non-commercial): credit, share-alike, never for money.
  Tier C (no derivatives, all rights reserved, or no licence): mechanics and ideas only; write original code and art.
- If the licence is unclear, stop and ask the human. Never settle it yourself.

## 2. Read the original

Decompile the original jar into `reference/src/` (`tools/decompile.ps1`; `reference/README.md`). Do not read whole
classes to find one fact: look up the member (`ctx.py get src:<alias>:<Class>.<member>`) or grep for the symbol.
For each feature in the phase write down, in the design note and with file and line anchors:

- registry entries (ids, properties, stack size, durability, creative tab);
- recipes with exact ingredients and quantities;
- numbers: damage, delays, ranges, chances, costs, light levels;
- behaviour code: what triggers it, what it changes, what it sends to the client;
- config options, language keys, textures and sounds it uses.

Read the original's own text (lang file, in-game guide pages) for intent: it often says what the code does not.
Prefer reading the numbers from code over trusting a wiki.

## 3. Split the work with the human

Propose the phase split before building. Put real choices to the human on one page, recommendation first (what to
defer, what to merge, how to treat an obsolete mechanic, which optional mods to support). For small calls state your
assumption in the notes and go on. Anything that would make the port behave differently from the original is the
human's decision, not yours (step 8).

## 4. Map old systems onto new ones

| Old (1.7.10 / 1.12) | NeoForge 1.21.1 |
|---|---|
| Item or block metadata | Separate items or blocks, or block state properties; item-stack variants become data components |
| Item NBT | Data components (`DeferredRegister.createDataComponents`), with a codec and a stream codec |
| `TileEntity` | `BlockEntity` with `saveAdditional`/`loadAdditional` (they take a `HolderLookup.Provider`) and an update tag |
| `ISidedInventory`, tank interfaces | Item/fluid capabilities (`RegisterCapabilitiesEvent`) |
| `SimpleNetworkWrapper` packets | Payloads (`CustomPacketPayload` + `RegisterPayloadHandlersEvent`) |
| `IExtendedEntityProperties` | Data attachments |
| Baubles | Curios (slots and tags are data) |
| Ore dictionary | Item and block tags |
| Recipes in code | Datapack recipe JSON, written by a generator |
| `GameRegistry`, `@EventHandler` init phases | `DeferredRegister` on the mod bus; events on the right bus |
| Forge events, coremods, ASM patches | Events first; mixins only when no event exists, and justify each |
| Config files | `ModConfigSpec` |
| Tick handlers, world gen classes | Server tick events with idle checks; `Feature`/biome modifiers in data |
| Sounds, particles, models in code | `sounds.json` and `.ogg` files, particle JSON, block and item model JSON |

Anything not in the table: look it up in the NeoForge sources (see `docs/playbooks/` for the common registrations),
do not translate from memory.

## 5. Data through generators

Recipes, tags, loot, models, blockstates, language and any other repeated JSON are written by a script in the
module's `tools/` and re-run, never typed by hand and never hand-edited afterwards. A generator is also where the
original's numbers live as named constants with the anchor of their source line. One entry point (`gen_all.py`) runs
them in order.

## 6. Code in the module's structure

One package per concern (`item/`, `block/`, `block/entity/`, `entity/`, `network/`, `client/`, `registry/`). Server
and client stay separate: no client classes in common code; client state arrives through a payload or an update tag.
No per-tick work for idle content: a ticker returns on its first line when there is nothing to do, and derived data
is cached. Mark any value that waits on a human answer as a named constant with `PROVISIONAL(<question id>)`.

## 7. Test as you go

Every new behaviour gets a GameTest that fails when the behaviour is missing (`docs/playbooks/add-gametest.md`). A
check that cannot fail does not count. Each manual in-game check the human must make becomes one line in a QA list.

## 8. When the port would differ from the original

If a faithful port is blocked (the host cannot do it, a 1.21 API changed, the brief seems to ask for something else),
**stop and report**: the original's line, what blocks a faithful port, and the faithful options you see (a custom
entity, an event, a small class). Do not build your own variant. A "deviation" is only what the human has already
decided, or a presentation detail with no gameplay effect.

## 9. Close the phase

1. `/verify-module`.
2. Update `docs/PORT_STATUS.md`: a table of what was ported, the mapping decisions, and a "needs in-game testing" list.
3. Bump `mod_version`, update `CREDITS.md`, update the decision log with every choice the human made.
4. `/deploy-to-pack` when the human wants to play it.

## Porting an add-on onto a host mod

When the original was an add-on for another mod (a magic or tech mod, say) and the target is that mod's NeoForge
version or an equivalent, the host's API is closed: you compile against its jar, you cannot read its source for free.

1. **Decompile the host** into `reference/src/` and read it the same way as the original. Never guess a signature or
   rely on memory of a similarly named API.
2. **Verify every call** you use in the decompiled host source before writing it, and keep a verified-facts file
   (`docs/api-notes.md`, one section per area: registries, events, data formats, rendering). Each fact gets the class
   and member it came from. A fact learned by a build error counts only once it is written there.
3. **Reference host content by id** (`host:item`) in data; do not copy the host's code or data files. Whether host
   assets may be reused depends on the host's licence and on written permission (`docs/LICENCES.md`).
4. **Map concepts, not names.** Write the table "original's concept -> host's concept" once in the design note (for
   instance resources, recipe types, research or progression systems, power units) and have every builder use it.
   Where the host has no equivalent, that is a design question for the human.
5. **Treat the host as optional where the original did.** Optional integrations go in a helper class behind a
   `ModList.get().isLoaded("<id>")` check, so that class is never loaded without the mod.
6. **Load-test against the host**, not just compile: the GameTest server loading the host jar is the check that your
   data references exist and your registrations are accepted.
