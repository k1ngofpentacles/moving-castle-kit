# libs/

Third-party mod jars this project **compiles against**, and nothing else. The build adds every `*.jar` here as
`compileOnly`: the jars are never shaded into your mod and never committed (`*.jar` in `libs/` is gitignored).

The template needs nothing here. When your mod depends on another mod:

1. Download the jar for **Minecraft 1.21.1 / NeoForge** from the mod's official page (CurseForge or Modrinth), or copy it
   from your game instance's `mods` folder.
2. Put it in this folder.
3. List it below (name, version, where to get it, licence) so the next person knows what to fetch.
4. Declare the dependency in `src/main/templates/META-INF/neoforge.mods.toml` (a `[[dependencies.${mod_id}]]` block), so the
   game refuses to load your mod without it, or marks it optional.

Check each mod's licence before you read or adapt its code: compiling against a jar is allowed by most licences;
copying its code or assets is not.

## Needed jars

| Jar | Where to get it | Licence |
|---|---|---|
| (none) | | |
