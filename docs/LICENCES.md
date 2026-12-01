# Licence tiers for porting and adapting mods

This is a working guide for deciding what you may do with someone else's mod. **It is not legal advice.** When money,
a large audience or a dispute is involved, ask the author or a lawyer. When in doubt, take the stricter reading and
ask the author in writing.

## The three tiers

| Tier | Typical licences | What you may do | What you must do |
|---|---|---|---|
| **A, permissive** | MIT, Apache-2.0, BSD, WTFPL, CC0, CC BY (any version), LGPL (with its terms) | Read, adapt and redistribute code, art and text | Keep the notices the licence demands, credit the author, say what you changed. LGPL: keep the licensed parts under LGPL, allow replacement of the library, and read its terms on static inclusion before you ship |
| **B, share-alike and/or non-commercial** | CC BY-SA, CC BY-NC, CC BY-NC-SA, GPL | Adapt with conditions | Credit; share-alike means your adapted part carries the same licence; non-commercial means you never charge for it, run ads on it or put it behind a paywall; GPL means the combined work is GPL |
| **C, no derivatives or all rights reserved** | CC BY-ND, CC BY-NC-ND, "All Rights Reserved", no licence at all, custom licences that forbid copying | Mechanics and ideas only: write original code and original art. Compile against the mod's jar if it is a dependency | Never copy its code, textures, models, sounds or text into your repository, never ship its jar, never redistribute altered copies |

Notes on the tiers:

- A game mechanic (what a block does, a number, a recipe's shape) is an idea, and is not what copyright protects;
  the code, art, sounds and prose that express it are. Tier C permits porting the mechanic from scratch. Copying a
  recipe table or a block of text is closer to copying prose than to copying an idea: write your own.
- "No licence" is not "free": without a licence, all rights are reserved.
- Compiling against a mod's jar to call its API is normal for an add-on; the jar stays out of your repository and your
  release (the template's `libs/` folder is git-ignored for this reason).
- A licence that says "no commercial use" also covers things you may not think of as commercial: donation walls,
  paid early access and ad-supported download links.

## Checking a mod's licence

1. **The jar:** `META-INF/neoforge.mods.toml` (or `mods.toml`, `mcmod.info`) has a `license` field, and many jars ship
   a `LICENSE` file at the root.
2. **The repository:** the licence file and the README, if there is a public repository.
3. **The mod page:** the download site's licence box and description.
4. **Compare.** Authors often change a licence in one place and not the others. **When they disagree, take the
   strictest reading** and keep the evidence (screenshots or links with dates) in your notes.
5. **Different parts, different licences.** Code, art, sounds and text may each have their own statement; a "library"
   folder or bundled dependency has its own licence. Check each thing you copy.
6. If nothing states a licence, treat the mod as tier C until the author says otherwise.

## Recording it

Keep these in every mod you publish:

- `CREDITS.md`: for each source, who made it, where, which licence (with the exact version), what you took (code, art,
  text, data, sounds), and for each copied or adapted file whether it is **unaltered** or **altered**. Name the files
  or folders that fall under each licence, so the boundary between your code and adapted code is clear.
- `LICENSE`: your own licence for your own code. Where adapted parts need a share-alike licence, say which parts.
- A line in the design note for each port: the tier, the licence and its source, who decided and when.

## Permission from an author

A permission outside the licence (for example "you may use my textures if your mod depends on mine") is worth having,
but only if you can show it:

- Get it **in writing** (email, issue tracker, a Discord message with a screenshot).
- Ask a precise question: what you want to use, whether copies and altered copies may be redistributed in your
  published files, whether the permission survives updates.
- Save the author's exact words and a dated screenshot in your repository (a `PERMISSIONS.md`), and credit them.
- Use only what the words cover. If the permission mentions "assets", it does not cover code.
- Prefer referencing a host mod's assets by id over copying them: a reference needs no permission to copy anything.

## Before you publish

- Run an asset audit over the repository: every texture, model and sound has a recorded source and licence.
- Check the history, not just the working tree: a restricted file you deleted last month is still in the git
  history. Publish from a clean clone made after you scrubbed it.
- Confirm no third-party jar, decompiled code or generated reference folder is committed (`git ls-files`).
- Check that your own `LICENSE` is compatible with everything you adapted.
