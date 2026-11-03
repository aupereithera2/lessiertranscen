# lessiertranscen 0.1 — compatibility fixes

Current release: **0.1.1**. Potion rain now lasts **20 ticks** (25 per tick, **500 total**) and arrow rain **40 ticks** (20 per tick, **800 total**). This is four times the duration of 0.1. All other rain parameters are unchanged. The 0.1 verification and settings below are historical.

Minecraft 1.20.1 / Forge 47, Java 17, Windows x64. Source: `src/main`, native implementation: `native`.

## Changes

- The entire `EntityRenderDispatcher.render` implementation is still replaced. Its body is inlined from the complete custom renderer, preserving the falling animation and actual `EntityRenderer.render` calls. TES 1.6.1 can inject into those calls. The packaged template is refreshed after reobfuscation. No external JAR or TES mixin is changed.
- Unattacked living entities retain their own health and alive/dead semantics, including independent health ledgers with a zero vanilla health slot. The first karma hit initializes the raw damage ledger if needed. Attack damage, karma permanence and Cutter execution remain active.
- Protected avatars remain in the actual ID/UUID, ticking, section and tracking stores when removal is attempted. Removal flags, capability invalidation, level callbacks, raw position writes and replacement of whole vanilla stores are guarded. Protection is conditional on positive native health and world registration. World-tick repair and revival remain as a fallback.
- Left click with the spawn egg, including clicking air, clears avatars across server dimensions. The server verifies the held item. The operation is synchronized to clients and saved as a clear epoch, so older avatars in unloaded chunks are rejected when loaded. New spawns still work.
- Chinese translation removed; English names are used.
- Bounded queries use vanilla section indexes instead of full-world scans. Getter wrappers and context associations are cached; global iteration is lazy. The native AES provider/key handle is reused. Damage and removal packets go to tracking players. Arrows expire after 20 world ticks even outside ticking chunks, preventing inactive projectiles from accumulating.

Rain settings are unchanged from the supplied completed source: **125 potions** (25 per tick over 5 ticks) and **200 arrows** (20 per tick over 10 ticks), with the same origins, randomness, parallel direction, speed, damage, cooldown and appearance. Projectiles and visual effects were not replaced with batches or particles.

Native health remains 300. Each accepted `hurt` deducts exactly one after manual armor calculation reaches one; the DLL enforces 250 milliseconds between deductions. AES-GCM authenticated native storage and encrypted save snapshots remain in use. This version uses JVMTI class transformation; older audit documents describe historical implementations.

## Verification

- `compatibility-replacement.log`: all **12 required GameTests passed**. Coverage includes direct removal without repair, whole-store replacement, callbacks and raw teleports, ordinary removal, private health ledger coexistence, indexed queries, rain geometry/counts, unticked-arrow expiration, global clear and rejection of old snapshots, native health/cooldown/death, karma/Cutter and eternal ice lifetime.
- `checks/TranscenRenderProbe.java` evaluates the packaged coremod script using Nashorn and reads the installed TES 1.6.1 mixin annotations/refmap. It verifies two exact TES injection targets in the complete replacement body, correct reobfuscation and absence of `zh_cn.json`.
- Isolated tests use Forge 47.4.26. The user's Forge 47.4.15 client, complete Omni-Mobs combat, visuals, sound and multiplayer still require in-game testing. These results do not claim a full client session with both external mods loaded.

## Build

`gradlew.bat jar`, Java 17. Native compilation uses the existing MinGW configured in `native/build-native.ps1` and Node for packaging. `processResources` embeds the renderer; `reobfJar` refreshes the template with the final reobfuscated class.

Isolated tests: `gradlew.bat runGameTestServer -PtranscenCheckRun=run-check-name`.
