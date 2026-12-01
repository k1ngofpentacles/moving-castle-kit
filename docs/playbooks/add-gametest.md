# Playbook: add a GameTest

NeoForge GameTests run in a headless server with your mod loaded: the cheapest way to check registrations, data and
behaviour without a window. There are two places to put one:

- **In the kit's runner** (`tools/pack-test`, the default; skill `pack-test`): tests live in the `packtest` helper mod,
  your mod loads from its built jar together with its dependencies, and the runner adds the datapack check, batch
  filter, FLAKY re-run and `results.json`. Use this.
- **In your own mod** (its `gameTestServer` run, `.\gradlew runGameTestServer > gametest.log 2>&1`): only your mod
  loads, with no dependency jars and none of the runner's extras. Tests then ship in your jar.

Both use the same test code. The steps below are for the runner; the differences for your own mod are in the last section.

1. **A test class** in `tools/pack-test/src/main/java/com/example/packtest/`, modelled on `ExampleModTests.java`:
   ```java
   package com.example.packtest;

   import java.util.ArrayList;
   import java.util.List;
   import net.minecraft.gametest.framework.GameTest;
   import net.minecraft.gametest.framework.GameTestHelper;
   import net.minecraft.world.item.ItemStack;
   import net.neoforged.neoforge.gametest.GameTestHolder;
   import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

   @GameTestHolder(PackTest.MODID)         // the runner's own namespace: only "packtest" tests are enabled
   @PrefixGameTestTemplate(false)          // template "empty" means packtest:empty, not packtest:classname.empty
   public final class MyModTests {
       @GameTest(template = "empty", batch = "mymod_items")   // batch starts with your mod id: run.py --batch mymod_
       public static void my_item_stacks(GameTestHelper helper) {
           List<String> problems = new ArrayList<>();
           ItemStack stack = TestSupport.item("mymod:my_item");
           if (stack.isEmpty()) problems.add("mymod:my_item is not registered");
           TestSupport.done(helper, problems);   // logs "Pack test: <problem>", then succeeds or fails
       }
   }
   ```
   Classes are found by the `@GameTestHolder` annotation scan; nothing is registered. A test that neither
   succeeds nor fails before `timeoutTicks` (default 100) fails. Refer to your mod's content by registry id (as above), or import its
   classes: the runner compiles against every jar in `<run dir>/mods`, which `run.py` fills before it compiles.
2. **A structure template is required.** `template = "empty"` loads `data/packtest/structure/empty.nbt`, shipped in
   `tools/pack-test/src/main/resources/`: 3x3x3 of air (the test plot is cleared first, so air is enough). For a bigger
   one write it with `tools/structures/nbt.py empty OUT.nbt 15 12 15` (if the kit's structure tool is installed), or save one
   with a structure block in a creative world and copy the `.nbt` from the world's `generated` folder. Put it in the same
   folder and use `template = "<file name without .nbt>"`.
3. **Write tests that can fail.** Collect problems in a list, and fail when the thing you compare against is empty or
   zero: assert the baseline first (a "before" value that must be non-zero), count how many things you checked and fail
   on 0, and include a negative case (something that must not match). A test that passes on an empty registry has
   tested nothing. The runner's `TestSupport.langKeys(modId)` returns an empty set when the file is missing: fail on it.
4. **Things over time.** `helper.startSequence()` (then `thenWaitUntil`, `thenExecute`, `thenSucceed`) or
   `helper.runAfterDelay(ticks, runnable)`; raise `timeoutTicks` for slow checks. `helper.spawn(type, x, y, z)`,
   `helper.setBlock(x, y, z, block)` and `helper.assertBlockPresent(block, x, y, z)` use coordinates relative to the
   template (`ExampleModTests` puts an item in a chest and reads it back a tick later).
5. **Players.** `TestSupport.player(helper, "prefix")` gives a fake survival player with an empty inventory
   (`FakePlayerFactory`). Neither it nor `helper.makeMockPlayer(GameType)` has a network connection, so test a payload
   handler's logic method, not the packet.
6. **Optional mods.** Code that names another mod's classes goes in a helper class behind `ModList.get().isLoaded(id)`
   so it is never loaded without the mod.
7. **Run.** Build your mod (`.\gradlew build > build.log 2>&1` in its folder), then from the kit folder
   `python -I tools/pack-test/run.py --batch mymod_ > packtest.log 2>&1` and read the log: it ends with
   `RESULT: PASS|FAIL`, with failing tests by name and message. After every `gradlew build`, run your batch: a jar that
   does not load must not stay the newest file in `build/libs`. Detail: `logs/latest.log`, `packtest-report.txt` and
   `results.json` in the run dir (`runDirs.packTest` in `workspace.config.json`).
8. **Record the result.** Add each test's name to the matching check in your QA list so the human sees PASS/FAIL
   next to the manual checks they still have to do (`results.json` has every test's result).

## In your own mod instead

Copy `data/packtest/structure/empty.nbt` to `src/main/resources/data/<modid>/structure/empty.nbt`, annotate the class
with `@GameTestHolder(ExampleMod.MOD_ID)` (your mod's id) and `@PrefixGameTestTemplate(false)`, and run
`.\gradlew runGameTestServer > gametest.log 2>&1` in the mod folder (the template's `build.gradle` already enables
your mod id). There is no `TestSupport`, so call `helper.succeed()` and `helper.fail(message)` yourself.

## Pitfalls

- The method must be `public static` and take only a `GameTestHelper`.
- A wrong template name is a "structure not found" failure of the test, not of the build.
- Tests share a world per batch: set `@GameTest(batch = "...")` to isolate tests that change global state (time of
  day, weather, game rules, other tests' blocks). A `--batch` prefix must match the batch name from its start.
- Do not leave test classes that need an optional mod unguarded: they fail to load when it is absent.
- When you rename the template mod, `ExampleModTests` fails ("not registered"): edit or delete it.
