---
name: deploy-to-pack
description: Build one of the workspace's mods and install the jar in the game instance's mods folder, moving the old version to the archive. Use when the human wants to test a build in game.
---

# Deploy a module to the game instance

Paths come from `workspace.config.json` (copy of `workspace.config.example.json`): `gameInstanceDir` (or `modsDir`)
is where jars go; `archiveDir` is where old jars are moved. If either is empty, ask the human to fill it in; do not
guess a folder. Deploy only to the instance named there, never to another copy of a game folder you happen to find.

1. **Check the game is closed.** A running instance locks its jars. On Windows,
   `Get-Process javaw -ErrorAction SilentlyContinue` shows Minecraft; if it is running, ask the human to close it.
2. **Verify** with `/verify-module`. Do not deploy a build that failed any step.
3. **Build** in the module: `.\gradlew build > build.log 2>&1`, then read the log. The jar to install is the one in
   `build\libs\` without `-sources` or `-javadoc` in its name.
4. **Find the old jars.** Read `mod_id` from `gradle.properties`. In the mods folder list every file starting with
   `<mod_id>` (including `*.jar.disabled`), and every other jar that declares the same mod id: open a suspect jar's
   `META-INF/neoforge.mods.toml` to check. Two jars with one mod id stop the game from loading.
5. **Move the old jar aside** into `<archiveDir>/<mod_id>/`. Never delete it, so the human can roll back. If the old
   jar was `.disabled`, ask before enabling the new one.
6. **Copy the new jar** into the mods folder. Never leave two versions of one mod there at once.
7. **Dependencies.** If the module's `neoforge.mods.toml` requires another mod from this workspace, deploy it too or
   confirm its installed jar is current.
8. **Tell the human** which jar replaced which, and give them the module's "needs in-game testing" list from
   `docs/PORT_STATUS.md` (or the changelog). After they test, read `logs/latest.log` and any file in
   `crash-reports/` they mention, in the instance folder. Do not claim anything works until they say so.
