# Worked example: porting one small item of a Thaumcraft add-on

This walks one small, complete piece of a real port through the procedure in `.claude/skills/port-legacy-content`:
the Pestle and Mortar of **Thaumic Bases** (a 1.7.10 add-on for Thaumcraft 4), ported to NeoForge 1.21.1 on top of a
closed host mod. It is the only file in the kit that names the real mods. The port is public.

Nothing here is a complete log; it shows the shape of the work. The original's behaviour is described in prose, with
no original code. The class shown is our new implementation.

## 1. Licence check of the original

The original states its licence in three places, and they disagree:

| Place | Statement |
|---|---|
| The repository's LICENSE file | CC0 |
| The repository's README | CC BY-SA 4.0 |
| The download page | CC BY 3.0 |

The rule is to take the strictest: **CC BY-SA 4.0**. That puts the original in tier B of `docs/LICENCES.md`: code, art
and text may be adapted, with credit and a mark of what changed, and anything adapted must be shared under the same
licence. The human confirmed the reading; the builder did not decide it. Consequences recorded in `CREDITS.md`:

- the adapted classes (this one included) are CC BY-SA 4.0 in every copy and fork;
- our own wiring code, build files and tag JSON stay MIT;
- every copied texture is listed as unaltered or altered.

The host mod (the magic system the add-on extends) is tier C: its code is compiled against and never copied.

## 2. Reading the decompiled original

The original jar was decompiled into `reference/src/` with `tools/decompile.ps1`. The item's class is short, so the
reader looked at the class directly (for a long class, `ctx.py get src:<alias>:<Class>.<member>`). What it does,
written down for the design record in the reader's own words:

- durability 256, stack size 1;
- when used as an ingredient in a crafting grid, it comes back (it is the "container item") with one more point of
  damage, and is gone when that damage would break it;
- it cannot be repaired;
- the registered ore-dictionary name is `pestleAndMortar`, which recipes use instead of the item;
- it has a base scanning-aspect set (the host's resource system), which becomes data.

The registry entry, the recipe that makes it and the texture name were noted with their file anchors.

## 3. The design record row

The design note for the phase (`design:<name>`) holds one row per item, so a builder needs no source:

| id | Original | Behaviour |
|---|---|---|
| `mortar` | `ItemMortarAndPestle` | durability 256, stack 1, returns itself with +1 damage as a crafting remainder (gone when it would break), not repairable. Ore name `pestleAndMortar` becomes the item tag `thaumicbases:pestle_and_mortar`. Base aspects as data |

Mapping decisions from `port-legacy-content` step 4 applied: `getContainerItem` becomes the crafting-remainder pair
on `Item`; the ore-dictionary name becomes an item tag; the aspect list becomes a data-map entry written by the
generator.

## 4. The human's decisions

The item itself needed none: it was faithful and had no mechanic the host could not express. The human's decisions
were the ones around it, collected on one page at the start of the phase, recommendation first:

- the licence reading above;
- the scope and phase split (which items belong in the first phase).

Calls the phase's executive made and recorded in the status document, not the human's: the host needs a root for the
research tab where the original had none, so one was chosen and noted there as a mechanical call.

A faithful port that raises no question is the normal case. When one does (say, an original behaviour the host
cannot express), the builder stops and reports it; it does not pick a variant.

## 5. The brief

A brief is a key list. A brief of the shape the builder receives (illustrative; the keys are examples, not the
original text):

```
# Brief B1-mortar
Task: Pestle and Mortar per design row `mortar`. One class, one registry line, tag, model, lang, aspects, recipe via
generator; a GameTest; no other items.
Context keys:
- design:tb-b1-design#items
- api:crafting-remainder
- play:add-item
- rule:builder#standing-rules
May touch: src/main/java/.../item, registry, tools/gen_b1.py, the test class. Nothing else.
Done when: generators run, the module builds, the batch passes with a test that fails without the behaviour.
```

`ctx.py pack` expanded the keys into one packet, so the builder started with everything it needed and read nothing
else.

## 6. The builder's work

`item/MortarItem.java` (adapted from the original under CC BY-SA 4.0, credited in `CREDITS.md`; rewritten for 1.21.1):

```java
public class MortarItem extends Item {
    public static final int DURABILITY = 256;

    public MortarItem(Properties properties) {
        super(properties.durability(DURABILITY));
    }

    @Override
    public boolean hasCraftingRemainingItem(ItemStack stack) {
        return stack.getDamageValue() + 1 < stack.getMaxDamage();
    }

    @Override
    public ItemStack getCraftingRemainingItem(ItemStack stack) {
        if (!hasCraftingRemainingItem(stack)) {
            return ItemStack.EMPTY;
        }
        ItemStack next = new ItemStack(this);
        next.set(DataComponents.DAMAGE, stack.getDamageValue() + 1);
        return next;
    }

    @Override
    public boolean isRepairable(ItemStack stack) {
        return false;
    }
}
```

The two stack-sensitive methods are NeoForge's `IItemExtension` versions (the plain `Item` ones take no stack and
cannot see the damage); the builder checked them in the NeoForge sources before using them. Damage is a data
component in 1.21, so `DataComponents.DAMAGE` replaces the old NBT tag. Registration is one line in the item
registry (`ITEMS.register("mortar", () -> new MortarItem(new Item.Properties()))`), and the tag
`pestle_and_mortar` lists it. The model, lang entry, aspects and recipe come from the generator, not hand-written
JSON.

## 7. The GameTest

Written to fail when the behaviour is wrong (the playbook's "tests that can fail"): it asserts the baseline first,
then each edge. (Shown simplified: the port's own test reports through a shared helper.)

```java
@GameTest(batch = "bases_", template = "empty")
public static void bases_mortar_remainder(GameTestHelper helper) {
    List<String> problems = new ArrayList<>();
    var item = TBItems.MORTAR.get();
    ItemStack fresh = new ItemStack(item);
    if (fresh.getMaxDamage() != 256 || fresh.getMaxStackSize() != 1) problems.add("durability " + fresh.getMaxDamage());
    ItemStack next = item.getCraftingRemainingItem(fresh);
    if (next.getItem() != item || next.getDamageValue() != 1) problems.add("remainder of a fresh mortar: " + next);
    ItemStack last = new ItemStack(item);
    last.setDamageValue(254);
    if (item.getCraftingRemainingItem(last).getDamageValue() != 255) problems.add("at damage 254 expected 255");
    last.setDamageValue(255);
    if (item.hasCraftingRemainingItem(last) || !item.getCraftingRemainingItem(last).isEmpty()) problems.add("at 255 it should be gone");
    if (item.isRepairable(fresh)) problems.add("repairable");
    if (problems.isEmpty()) helper.succeed(); else helper.fail(String.join("; ", problems));
}
```

It checks the edge (254 gives 255, 255 gives nothing), not just the middle, and the negative (not repairable). The
batch name lets the runner run just this module's tests.

## 8. The QA check

A GameTest cannot judge feel, so the human gets one manual check, written when the work was done and kept to the
final-product pass (one check per player-facing feature):

> Give yourself the Pestle and Mortar and some tobacco leaves. Craft a tobacco pile in the arcane workbench several
> times. The mortar stays in your inventory each time and its durability bar shrinks a notch; it is not usable in an
> anvil repair.

The test list says "PASS" next to the automated checks that already ran (`bases_mortar_remainder`), so the human
spends time only on what a test cannot see.

## What the walk-through shows

- The licence was settled before a line was read, and by the human.
- The original was read once, written down in a design row with anchors, and the builder never touched the source.
- The brief was a list of keys with a stated end, not a pasted pile of context.
- The one API fact the port depended on was verified in source, not remembered.
- The test fails if the behaviour is wrong; the QA check is the part only a person can judge.
