# 0.1.2 loading/connection fix and manifestation BGM

Evidence from the user's running game (2026-11-03):
- Two read-only thread dumps found the render thread inside TranscenWeave.transcenRecheck -> TranscenAllReturn.transcenForeign. The first dump was at process elapsed 504 seconds; the next still showed the same outer scan. Per-class/per-mod filesystem membership checks and individual VM retransforms ran on the render thread.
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
