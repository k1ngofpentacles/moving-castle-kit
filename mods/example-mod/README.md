# Example Mod

A blank NeoForge 1.21.1 mod: one registered item (`example_item`) with a model, a placeholder texture, a language file
and a `neoforge.mods.toml` that Gradle writes from `gradle.properties`. Copy it, rename it, build on it.

Fixed by the kit: Minecraft 1.21.1, NeoForge 21.1.265, ModDevGradle 2.0.136, Gradle 8.14.3 (wrapper included), JDK 21.

## Rename it

1. Copy this folder next to it (for example `mods/my-mod`).
2. In `gradle.properties` set `mod_id` (lowercase letters, digits, underscores), `mod_name`, `mod_version`,
   `mod_group_id`, `mod_license`, `mod_authors`, `mod_description`.
3. In `settings.gradle` set `rootProject.name` to your mod id.
4. Rename the package folders `src/main/java/com/example/examplemod` to match `mod_group_id`, and change the
   `package` lines. In `ExampleMod.java` set `MOD_ID` to your `mod_id` (and rename the class and its `@Mod` use if you like).
5. Rename `src/main/resources/assets/examplemod` to `assets/<mod_id>` and change the `examplemod:` namespaces inside
   the item model and `lang/en_us.json` keys (`item.<mod_id>.example_item`). Also edit the namespace in
   `tools/make_texture.py` (`OUT`) if you keep it.
6. Replace `LICENSE` holder name (or the licence), and the texture (`python -I tools/make_texture.py` redraws the placeholder).

## Build

```
.\gradlew build > build.log 2>&1
```

The jar is `build\libs\<mod_id>-neoforge-1.21.1-<version>.jar`. The first build downloads NeoForge and takes a few
minutes. Redirect to a log file as shown: piping Gradle into `tail`, `grep` or `head` can hang on the Gradle daemon.

Run the game from the project with `.\gradlew runClient`, a dedicated server with `.\gradlew runServer`, and the GameTest
server with `.\gradlew runGameTestServer` (add `@GameTest` tests; the run config already enables your mod id).

## Third-party mods

Compile-only jars go in `libs/` (see `libs/README.md`). They are gitignored; never commit them.
