# Reference material

Original jars and decompiled sources, for **reading only**. Nothing here is committed or shipped (`.gitignore` keeps
everything in this folder except this file out of git), and much of what you will put here is All Rights Reserved. Check
a mod's licence before adapting anything from it: reading to learn an API is one thing, copying code or assets is another.

| Folder | Contents |
|---|---|
| `jars/` | The jars you want to read: the originals you are porting, and the mods you build against. Subfolders are fine (for example `jars/legacy-1.7.10/` and `jars/modern/`); the decompiler searches them all |
| `src/<jar name>/` | Vineflower output, made by `tools\decompile.ps1` |
| `unpacked/<jar name>/` | Each jar's resources (data, assets, lang), unpacked |
| `tools/` | Vineflower, downloaded on first run |

The folder names are the defaults in `workspace.config.json` (`referenceJarsDir`, `referenceSrcDir`,
`referenceUnpackedDir`); change them there.

Decompile with `powershell -ExecutionPolicy Bypass -File tools\decompile.ps1`, or `-Jars a.jar,b.jar` for just some.

Minecraft and NeoForge sources: the artifacts ModDevGradle downloads on a project's first build sit in the Gradle cache
(`%USERPROFILE%\.gradle\caches`); decompile the one you need the same way, or browse them in your IDE after importing
the project.
