# 0.1.1

## Audio update

- Each active arrow-rain tick emits three simultaneous vanilla `ARROW_SHOOT` sound instances, with independent seeds and pitch 1.12–1.20. The server sends them only to players within 64m; attenuation is extended so the edge of that delivery radius remains audible.
- During this mod's own client lightning tick, vanilla thunder and impact sound instances retain their sound resolution, position, category and timing, with volume multiplied by 2 and pitch multiplied by 1.15. Regular lightning is unaffected by this scoped sound wrapper.
- Built using `gradlew.bat jar`; no tests were run for this audio update. Volume multipliers are Minecraft sound parameters.

## Current update: zero-health presentation and idle flight

- Both rain cooldowns are now 200 ticks (10 seconds). Durations and emission rates remain 20 ticks / 500 bottles and 40 ticks / 800 arrows.
- Target eligibility depends on being a LivingEntity, same-type/player-mode exceptions and range, not `isAlive` or positive health. Physically removed old references are released by the target selector.
- Each combat tick sweeps nearby eligible LivingEntities within 256m for nonpositive reported/effective health and enters the execution chain, refreshing zero-state synchronization for pending executions.
- Boss metadata is captured before damage. Zero-health ownership/cap synchronization precedes the explicit death callback. A dedicated client notice can establish empty-bar presentation even after entity removal; recent vanilla boss packets identify previously displayed bars. Empty bars resist removal/update packets while displayed, and remain for about 1.5 seconds with at least one submitted render frame. Cached HUD states holding an entity reference also report zero for the executed object. Spawn-egg reset clears these temporary records.
- Idle flight uses a fixed 32m sphere and stays at least 10m above the motion-blocking surface, including sampled intermediate positions. Newly added idle avatars are lifted above the surface immediately. Combat flight settings are unchanged.

This update was compiled and packaged with `gradlew.bat jar`. No further tests were run after the user's instruction to stop testing. Earlier verification sections below describe previous builds.

## Idle freeze hotfix

Live thread capture `freeze-011-threads.txt` identified the integrated server spinning in `LivingEntity.tick`, at `TranscenTopology.transcenOldYaw`. The old-angle guard refused the +/-360 writes used by vanilla normalization loops, so crossing a yaw boundary made those loops permanent. All four interpolation-angle guards now allow exactly the same floating-point `previous + 360F` / `previous - 360F` operations, while rejecting unrelated forced rotations. Current-angle protection remains in place.

`idle-freeze-fix-final.log`: one targeted regression completed 400 real vanilla idle ticks, verified the fixed 16m flight center, normal health, and rejection of non-equivalent external interpolation changes. The frozen game was also recovered by redefining only this mod's `TranscenTopology` class; its subsequent server stack left the angle loop and resumed world/chunk updates. The one-off recovery helper is under `checks`, not installed as a gameplay mod.

- Potion rain: 20 ticks, 25 bottles per tick, 500 total. Arrow rain: 40 ticks, 20 arrows per tick, 800 total. Existing directions, damage, speed and cooldown are retained.
- Idle flight follows a fixed center selected when idle begins; the next movement is clamped to a 16m sphere. Combat target selection proactively searches living entities within 256m and excludes avatars, creative players and spectators.
- Spawn-egg left click clears all avatars and their protected bars, including orphaned bar records and older unloaded avatar snapshots. It executes vanilla `time set 1000` and `weather clear` from the player's dimension.
- An attack reaching zero reported health enters the complete Cutter execution chain. Existing manual boss-progress packets still report zero health for executed targets.
- Avatar rendering uses full-bright packed light. AI controls heading and look direction; external setters/direct rotation-field writes are gated, including interpolation angles. Server AI orientation has a separate client synchronization packet.
- Lightning uses vanilla geometry with pure-red vertices (RGB 1,0,0), matching the original TranscenLightning color without copying its implementation.
- Live-avatar boss bars have independent client ownership. Unauthorized vanilla boss packets are rejected; a post-mixin render hook draws the standard red bar texture/layout without a cancellable Forge overlay event. Original guard implementations are restored from this mod's own class resources. Death, authorized dismissal and spawn-egg reset remove the records.

Verification: `release-011-final.log`, four targeted short GameTests passed (rain counts/geometry; idle boundary, targeting and rotation; boss packet filtering and simulated mixin cancellation; zero-health execution and egg reset/time/weather). No full client visual session was run for this release. Arbitrary native/GPU tampering in the same process cannot be guaranteed against.
