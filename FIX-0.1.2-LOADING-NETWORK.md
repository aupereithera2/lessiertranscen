# 0.1.2 loading/connection fix and manifestation BGM

Evidence from the user's running game (2026-11-03):
- Two read-only thread dumps found the render thread inside TranscenPatch.transcenRecheck -> TranscenAllReturn.transcenForeign. The first dump was at process elapsed 504 seconds; the next still showed the same outer scan. Per-class/per-mod filesystem membership checks and individual VM retransforms ran on the render thread.
- latest.log at 05:14:37 reports missing SynchedEntityData while constructing a foreign LivingEntity immediately after the transformation dialogue. The old blanket primitive/void returns included the overridden defineSynchedData initialization invoked by the vanilla Entity constructor.
- At 05:14:38 the connection closed with readerIndex(1) + length(4) exceeds writerIndex(1). The screenshot matches this disconnect. The old blanket void-return guards also affected registered mod packet encoder callbacks, producing a header-only payload. The log does not identify the specific malformed packet type, so the exact packet class cannot be attributed from this evidence.

Changes:
- Index every .class entry in the same Forge mod roots once. Each CFLH membership query is now an in-memory set lookup; no class/mod Cartesian filesystem search.
- Keep the same candidate classes, primitive/void method returns, type defaults, visual-contract exclusions and packet-version handling. Keep all current native health/entity defenses and revival.
- Retain immediate critical vanilla health/GUI protection, then prepare existing classes on a background worker in batches of 64 through JVMTI RetransformClasses. Skip classes already fully visited by the installed CFLH. Failed batches fall back to individual retransforms. New classes still receive the same CFLH processing.
- An entity cannot finish entering the world and allReturn cannot switch on until the preparation future is complete. This prevents a partial-preparation protection gap.
- allReturn now checks execution context only when active. Vanilla Entity/LivingEntity/Mob constructor scopes may run their synchronized-data initialization. Vanilla packet encoder/decoder scopes, Forge tryEncode, and the precise Forge decode/index-setter adapter descriptors may finish byte serialization. The Forge tryDecode dispatch scope and post-decode gameplay handlers are deliberately not exempt. There are no foreign mod/class/member/registry-ID hardcodes, no foreign jar edits, and no new instrumentation/native/Mixin interception.
- Add the supplied body's original BGM to this mod's own assets as music/manifestation.ogg (streamed, one looping instance per client). Play only with a completed manifestation in the current dimension; stop on egg reset, disappearance, dimension unload or logout. Suppress vanilla background music while the loop is active.

Version remains 0.1.2. Validation is compilation only: no tests or game launches, following the user's standing instruction. The performance change and disconnect fix have not been runtime-verified in the user's modpack.

## Additional 05:47:54 server crash: startup tooling
The new crash report records an initialization failure: Cannot prepare existing class guard, naming a foreign bytecode visitor. The background preparation failed and its future was rethrown from the entity/world readiness barrier. This is distinct from the earlier malformed-packet disconnect. The boolean native API does not expose the exact JVMTI rejection code, so that lower-level reason is not established by the report.

Fixed eligibility at both preparation and CFLH entry: compare actual class-loader identity and Java module-layer ownership. Types in startup/service loaders, and visitor/plugin types based on non-JDK startup-layer APIs, are not game-runtime candidates. Identify these structurally from loaded Class/Module objects, with no hardcoded foreign mod/class/member names. Apply the same exclusion for future class definitions using dynamically recorded startup API names. This keeps the gameplay entity, item, tick, attack and defense allReturn contracts; it does not add interception of Mixin/native/instrumentation infrastructure. Keep the readiness barrier and retain fatal diagnostics for unexpected game-layer preparation failures instead of silently enabling partial coverage.

Compiled only; no tests or game launch.

## Additional 06:03:15 crash and authorized GeckoLib compatibility
The next report names GeckoLib's GeoCube during the same preparation-failure path. The previous startup-layer filter therefore did not resolve every failure. The report still lacked a JVMTI error code; the exact native rejection cause is not proven.

The user explicitly authorized targeting GeckoLib because its animation/rendering functions are unrelated to combat strength. GeckoLib's mod root and package software/bernie/geckolib/ are now excluded from preparation and CFLH rewriting. This does not exempt entities or attack/defense code in other mods merely because they implement/use GeckoLib animation APIs. All game entity protection, silent sweep and allReturn remain.

The final ASM writer now reuses its input reader's constant pool, retaining existing indices for copied attributes rather than constructing an unrelated pool. Native retransformation diagnostics retain the actual per-thread JVMTI error code and error name for any future failed class instead of reporting only a boolean. This is diagnostics, not a new interception mechanism.

Validation: compilation only, no tests or game launch.

## Sky-only drawing, visible color cycling and audible boss music
The previous AFTER_SKY handler cleared the entire color framebuffer and left its clear color modified. Replace it with an opaque far-plane quad: depth LEQUAL at depth 1, depth writes off, then restore projection/model-view, shader/color, depth/cull/blend state. It never clears any framebuffer or changes fog/lighting. Previously drawn terrain/entities retain their depth protection; later terrain/entities render over the sky as usual.

Boss fill color is now encoded directly in texture vertices (same original bar texture) and uses a stable monotonic client clock: red/yellow/green/blue/purple every 400 ms. Repeated state heartbeats do not reset the phase. This continues when world time is frozen or moved backward. Sky color uses the same independent clock with the original two-second interval. Names remain red.

Read-only inspection of this user's options found music=0.0, record=0.0, master=1.0, hostile=1.0. The previous BGM used the muted MUSIC category. The boss-specific streaming loop now uses HOSTILE, honoring master and hostile volume without changing options.txt. It is driven from the protected render tail as well as client ticks, throttled, and restarts if its sound channel disappears. Egg clearing/world exit still stop it.

Compiled only; no tests or game launches.

## Expanded allReturn and event-independent execution (reference c5aa7d7)
Compared the user-supplied agent AllReturnTransformer and server sweep entry points. Its exclusion list preserves vanilla health/removal/tick lifecycle contracts. Our previous implementation instead returned from those contracts; it also rejected an entire mixed gameplay class for one client-shaped method, and rejected runtime subclasses of Forge's startup-layer event-bus API. These are significant behavioral differences. Read-only inspection confirms the target mod uses both a living proxy and a separate logical owner plus a replacement EventBus; none of those foreign identifiers are compiled into this mod.

- Preserve MC-mapped/SRG health, damage, removal, tick and synchronized-data lifecycle contracts, while guarding the called custom behavior/helpers. Preserve compiler-generated accessors and byte-serialization safety.
- Apply the client-signature exemption per method, not per mixed gameplay class. Keep actual vanilla renderer subclasses and explicitly authorized GeckoLib compatibility.
- Allow game-visible child loaders and Forge/Minecraft API inheritance without categorizing the mod subclass as startup tooling. Actual independent startup tool types remain excluded.
- Add a final vanilla MinecraftServer.tickServer hook for the same silent sweep and anchor maintenance, deduplicated by server identity and server tick count. It remains active if Forge events are suppressed. Add vanilla server shutdown reset.
- During manifestation, reject ordinary new entity registration at the vanilla PersistentEntitySectionManager entry points (including the without-event path), preventing repeated proxy insertion. Avatar entities, transformation lightning and normal player login remain allowed. The existing global sweep handles players through their ordinary death/respawn connection lifecycle. Egg reset disables this gate along with allReturn.
- Add a vanilla LevelRenderer sky-tail path and a protected GUI-tail attack-key path so the sky and egg reset still function when the event bus is suppressed. Retain sky-only drawing, independent bar color clock and boss BGM.

This update keeps CFLH. No Java Agent fallback was necessary for these identified coverage/entry-point differences. No foreign entity class, field, method or registration ID is hardcoded. No foreign jar was modified. No native/instrumentation/Mixin interception was added. Only compilation is performed; actual defeat of the named mob is NOT runtime-verified.
