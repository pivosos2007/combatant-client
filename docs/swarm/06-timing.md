# Wave 1 — TIM slice (PingSpoof, FakeLag, Blink, NoDelay)

## TIM-01 — Blink pulse/limit release bounded per tick instead of flush-all burst

- Files: src/main/java/combatant/client/features/module/modules/player/Blink.java:61-68, Blink.java:113-143; read-only refs src/main/java/combatant/client/util/network/BlinkManager.java:320-338, src/main/java/combatant/client/util/network/BlinkManager.java:286-304
- Problem: pulse expiry and limit-action FLUSH called `BlinkManager.flush(TransferOrigin.OUTGOING)`, which replays the entire held queue in one call/tick (Blink.java pre-edit lines 106-122). Burst size equals queue size, unbounded up to the limit setting (max 1000 queued packets, Blink.java limit setting). A vanilla client emits at most one movement packet per tick, so a whole-queue replay in a single tick is a packet pattern no vanilla client produces; the longer Blink held, the larger the one-tick burst.
- Change: pulse expiry and limit-FLUSH now set a `draining` state; `onTick` releases via `BlinkManager.flushMovePackets(2)` (two positioned movement packets per tick, FIFO order preserved including interleaved tick-end/action packets) until the outgoing queue is empty, then restarts the pulse clock and ghost origin. Disable/correction paths keep their immediate flush/drop semantics. `flushMovePackets` replays snapshots of both origins, so when incoming snapshots are queued (another consumer such as Backtrack shares the queue) the drain falls back to the origin-filtered `flush(OUTGOING)` instead of releasing foreign packets early.
- Why this way: 2 moves/tick is the smallest rate that empties the queue in bounded ticks while queueing continues at 1 move/tick (1/tick never catches up, queue grows to the limit and stalls). Rejected: pacing the disable flush from Blink — impossible in-slice, because `EventBus.dispatch` skips disabled modules (EventBus.java dispatch gate) and `ModuleManager.runModule` skips disabled modules (ModuleManager.java:166-168), so Blink has no tick after disable. Rejected: calling `flushMovePackets` unguarded, because it would replay Backtrack-held incoming packets early.
- Risk: pulse/limit releases now take several ticks; server position lags slightly longer during drain. Checked cannot break FIFO: `flushMovePackets` walks the same FIFO queue and replays in order (BlinkManager.java:320-338). Checked disable mid-drain: `onDisable` clears `draining` and flushes/drops as before (Blink.java:88-102).
- Verification: read BlinkManager.flush/flushMovePackets implementations and BlinkPacketEvent default action; traced onEnable/onDisable/onTick lifecycle; confirmed handlers are gated on enabled state in EventBus.dispatch and ModuleManager.runModule.

## TIM-02 — Blink per-tick queue count without stream allocation

- Files: src/main/java/combatant/client/features/module/modules/player/Blink.java:113, Blink.java:155-163 (read-only ref: BlinkManager.getPacketQueue)
- Problem: `onTick` counted queued outgoing packets with `packetQueue.stream().filter(...).count()` every tick while Blink is enabled, allocating a stream pipeline per tick for a plain count over a concurrent queue.
- Change: replaced with a plain loop in a `countOutgoing()` helper over the same live queue; weakly-consistent iteration semantics unchanged (ConcurrentLinkedQueue).
- Why this way: allocation removal only; a new BlinkManager counting API would touch a non-owned path for no benefit.
- Risk: none semantic — same predicate (`origin == OUTGOING`), same source queue.
- Verification: callers of `getPacketQueue()` read (Blink onDisable removeIf, BlinkManager internal uses); count result feeds identical limit comparison.

## TIM-03 — Blink renderWorld allocates queued-position list only when trail renders

- Files: src/main/java/combatant/client/features/module/modules/player/Blink.java:187-189 (moved from method top); read-only ref BlinkManager.getQueuedMovePositions (allocates ArrayList plus one Vec3 per queued positioned move)
- Problem: `renderWorld` called `getQueuedMovePositions()` unconditionally before the `serverPos == null` check and before checking `renderGhost`/`renderTrail`. Every rendered frame allocated a list and a Vec3 per queued move even when trail rendering was off or `startPos` was null; `getPosition(tickDelta)` was likewise computed even when only the ghost rendered.
- Change: fetch `positions` and `playerPos` inside the `renderTrail` block only, after the `serverPos == null` early return. Ghost rendering path unchanged.
- Why this way: lazy fetch at the single use site; rejected caching the list across frames because the queue changes on packet events between frames.
- Risk: trail geometry identical — same list, same `playerPos`, same trimming loop; only the fetch moved. Checked: `positions`/`playerPos` have no other readers in the method.
- Verification: read full renderWorld method pre/post edit; confirmed `getQueuedMovePositions` reconstructs from queue state each call (no shared mutable result).

## TIM-04 — PingSpoof documented maximum hold corrected to 1200 ms

- Files: src/main/java/combatant/client/features/module/modules/player/PingSpoof.java:37, PingSpoof.java:51-52
- Problem: class doc stated delay stays under the vanilla 15-second keep-alive timeout "by construction (max 1000 ms)", but the settings allow delay 1000 ms plus jitter 200 ms, and `onPacketSend` adds both (`wait = delayMs + random(0..jitter)`), so the true construction maximum is 1200 ms, not 1000 ms. Documented contract was wrong.
- Change: doc now states max 1200 ms (1000 ms delay plus 200 ms jitter). No behavior change.
- Why this way: smallest correct fix; tightening the settings to make 1000 ms true would change user-visible ranges for a cosmetic claim.
- Risk: none (comment only). The 15 s timeout claim itself is unchanged and still comfortably above the corrected maximum.
- Verification: read QueueController (monotonic FIFO, pong flush on toggle-off, flushAll on disable, connection-identity check in `release`) and settings bounds; traced delayed pong order: held pongs flush before an immediate pong is sent (PingSpoof.java QueueController.onOutgoingPacket), preserving FIFO; foreign-connection replies dropped in release.

## Audit notes — no change made

- PingSpoof QueueController: traced keep-alive/pong hold, monotonic send-at clamp, pong flush when delay_pongs toggled off (onOutgoingPacket + tick), flushAll on disable, and connection-identity drop on release. No provable order/drop defect found in owned code. Held entries across a server switch are dropped at release by the connection check; maximum extra hold is bounded by the 1200 ms construction max.
- FakeLag.java: module is a thin front-end; config sync each tick builds one Config record and one EnumSet. No provable timing defect found in owned code. Queue release on disable and on safety packets lives in FakeLagController (non-owned); see Needs coordinator in final report.
- NoDelay.java: input pacing traced — `BlockPlacementInputEvent` is posted from `startUseItem` (MinecraftMixin placement input hook), at most once per tick, so fast-use send rate is bounded by one use attempt per tick regardless of the 10-100 ms interval settings. Cooldown fields forced to 0 in onTick (item use, block breaking, jump) self-correct on disable because vanilla decrements the same fields toward 0; no restore is needed. Timers reset in onDisable; accurate-placement state clears on disable and on WorldChangeEvent. No provable defect found in owned code.

## Unverified

- Whether any specific anticheat accepts/rejects the paced Blink drain, reduced burst, or PingSpoof holds on a live server. No live-server evidence was collected; the change is justified only by the packet-shape bound (unbounded one-tick burst) readable in code.
- Whether `PacketEvent.Send` for keep-alive/pong replies is ever dispatched off the client thread (PingSpoof QueueController uses ConcurrentLinkedQueue but a plain `lastQueuedSendAtMs`); traced vanilla reply paths run on the game thread, so no change made.
- Blink disable/correction flush burst size (up to the limit setting) — pacing it requires a drain driver that runs while the module is disabled, which owned code cannot provide (see TIM-01).
- NoDelay accurate-placement multiple uses per tick and FastBreak NORMAL premature STOP/ABORT pair: feature semantics owned by other slices/settings; not changed here.
