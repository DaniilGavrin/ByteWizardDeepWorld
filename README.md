# ByteWizard DeepWorld

Internal engineering project; not part of ByteWizard's official product portfolio. No update URL or automatic updater.

Minecraft 1.21.1 / NeoForge 21.1.268 / Java 21.

**Experimental: back up the entire save and test a copy first. Do not remove the mod or reduce the configured depth after building below the previous limit.**

- Extends the `minecraft:overworld` dimension type to min Y -1024 by default before registry freeze, preserving the original upper boundary and other dimension settings. A definition already at or below the target is retained. Other dimensions that deliberately reuse this exact type will share its height.
- Leaves noise settings unchanged. The new lower volume is intended to be empty; custom generators/features may behave differently.
- Replaces only bedrock at Y -64 through -59 in the actual Overworld, only in loaded chunks in a 5x5 square around players. This includes any player-placed bedrock in that exact band.
- Copies only the relevant palette on the server thread; workers never read or write live world state. Block changes are verified and applied on the server thread with count/time budgets. Persistent per-chunk revision marks avoid repeated scans.
- On read, modern fully generated chunks whose saved lower section differs are rebased: heightmaps and lighting are rebuilt by vanilla, and section-relative post-processing/upgrade indices are shifted. Partial chunks and older-version retrogen are not explicitly migrated; test them separately.
- No forced chunk loading, no custom blocks, no external services.

Config: `config/bytewizard-deepworld.toml`. Depth and worker count require restart. The requested minimum Y must be divisible by 16. A per-save depth marker blocks later shrinking while the mod remains installed. It cannot protect a save opened without the mod, or infer the original bounds on first installation.

Commands (permission 2): `/deepworld status|stats|queue|pause|resume|rescan`. Rescan clears the persistent migration marker of loaded chunks near the command source in the Overworld.

## Build and acceptance

Run `gradlew.bat clean build` on Windows, or `./gradlew clean build` on Linux. Install the resulting JAR on both sides for testing. First test on a backup copy with the existing DeepWorld datapack, then separately on a copy without it. Check old and new chunks, block placement at Y=-1000, save/reload, existing machines and portals, and verify Nether bedrock remains intact. Do not deploy to the only copy of a world until accepted.

