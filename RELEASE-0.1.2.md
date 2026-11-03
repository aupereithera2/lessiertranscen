# LessierTranscen 0.1.2

- Records each acquired target UUID and the world game time. At 600 ticks, searches all server dimensions for that UUID; an entity still present triggers the one-time transformation.
- First, a downloaded animated TV no-signal static texture covers the entire client screen for one real second, including hidden-GUI mode. After the obstruction ends, the local chat receives `TRANSCENDENCE ZOMBIE: You are interesting.`; the speaker is red and bold.
- Next, spawns 20 LessierTranscenLightning per tick for exactly five ticks (100 total) on the avatar. After this ceremony the entity becomes `TRANSCENDENCE ZOMBIE Manifestation`.
- Uses the original body's boss-bar texture under this mod's own asset path. Fill color switches red/yellow/green/blue/purple every eight game ticks (0.4 seconds at 20 TPS). The red entity/boss name does not cycle.
- Matches the body's sky behavior: clears the sky background, cycling red/yellow/purple/green/cyan every 40 ticks. No sky effect before the completed transformation.
- After transformation, stops both combat and idle flight, and stops fireballs, lightning attacks, eternal ice, arrow rain and potion rain. It remains suspended and performs one server-wide sweep per tick over loaded entities across dimensions. Same-kind avatars and the established creative/spectator player exclusions remain; transformation lightning is allowed to finish its short visual lifetime. Other living entities receive full current-health karma damage, a forced zero-health synchronization and silent removal, without hurt animation, sound, particles or loot. Nonliving entities are removed too. Players follow their normal death/respawn connection lifecycle.
- Batched silent removal copies each world index once for the entire sweep, avoiding repeated whole-world map copies for every projectile or mob.
- Retains the existing protection system. The new allReturn uses only the already installed JVMTI ClassFileLoadHook and reversible conditional early returns. It adds no instrumentation attachment, native interception or Mixin interception.
- Foreign mod ownership is determined from Forge mod-file metadata. There are no targeted foreign mod IDs, entity IDs, class names, method names or field names. Only concrete primitive/void methods are guarded; object-return methods and constructors are left intact. Vanilla client rendering contracts and network-version predicates are preserved, as needed by the referenced allReturn design. No foreign jar is edited.
- Saves UUID timers and transformation stage in entity NBT. Stage packets restore late-joining clients. The existing left-click egg action clears avatars, boss bars, static obstruction, transformation sky and remaining custom lightning, and disables allReturn. Its time/weather reset remains.

Validation: compiled with `gradlew.bat jar --offline`; no tests or game launches were run, as requested. Actual modpack behavior is not runtime-verified.

TV static asset: GravelTravel22, [Television static.gif](https://commons.wikimedia.org/wiki/File:Television_static.gif), [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). Converted its five original frames into a vertical PNG atlas without redrawing; the derivative atlas remains CC BY-SA 4.0. This asset's license does not change the source-code license.

## Loading / connection fix and BGM
See FIX-0.1.2-LOADING-NETWORK.md for the observed thread/log evidence, startup indexing and batched CFLH preparation, constructor/codec integrity handling, and the looping original-body BGM. Full gameplay allReturn selection and entity defenses remain. The BGM stops with all transformation rendering on the egg's left-click reset. This update was compiled only, without tests or a game launch.
