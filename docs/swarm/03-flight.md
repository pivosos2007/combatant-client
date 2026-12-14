# Wave 1 — flight slice (W3FlightB)

## FLY-01 — Glide-start packets sent while stopping glide and every tick while already gliding

- Files: `ElytraFly.java:244-256`, `ElytraFly.java:257-263` (forged restart kept), `ElytraFly.java:719-725` (`sendStartGlidingPacket`)
- Problem: Same tick called `player.stopFallFlying()` then `sendStartGlidingPacket(player)`, which sends `ServerboundPlayerCommandPacket.Action.START_FALL_FLYING` — local stop contradicted by explicit start command. While `player.isFallFlying()` already true, durability branch sent a fresh START packet every tick (`onTick` fell through each tick and re-set `needsToRestart`). Vanilla start is a transition event, not per-tick; forge-only path in the `else if (needsToRestart …)` branch is the one place a not-flying player needs the packet.
- Change: Removed START send from stop branch (stop only). Removed START send from already-flying durability branch; kept `needsToRestart = true` so forged restart still fires when glide actually drops.
- Why this way: Removing redundant/contradictory sends preserves intended forged restart. Alternative (send STOP_FALL_FLYING from stop branch) rejected: no STOP action usage exists anywhere in repo, enum existence in 26.3 unverified statically within slice, and deleting the contradicting START cannot be worse.
- Risk: Durability exploit may have relied on duplicate START packets being accepted by some server. Static check only proves client already fall-flying locally, so duplicates carry no state transition. Needs live/coordinator check if exploit efficacy is claimed.
- Verification: Read all `sendStartGlidingPacket` call sites (stop, durability-flying, durability-restart, PACKET auto-start at `:649`). Callers traced: stop branch returns immediately; flying branch sets restart flag consumed next non-flying tick.

## FLY-02 — ElytraFly firework handler applies vanilla rocket formula, vanilla applies it again

- Files: `ElytraFly.java:681-705`, `FireworkRocketEntityMixin.java:57-85` (read-only), `ElytraFlightPhysics.java:32-34` (read-only), `SuperFirework.java:73-95` (read-only)
- Problem: `FireworkEvent` replaces rocket input velocity (`FireworkRocketEntityMixin` wraps `getDeltaMovement`, ordinal 0). Repo documents vanilla final as `0.5 * input + 0.85 * look`. Old handler set input to `v + look*boost + (1.5*look − v)*0.5 = 0.5v + (0.75+boost)*look`, i.e. already-final velocity; vanilla then applied formula again, converging to look velocity twice per tick. Mixin already substitutes movement rotation for look angle (`resolveMoveRotation` → `getMovementRotation`), same rotation handler used, so no prediction mismatch justified double application. Ran even with velocity control off (default), `boost = 0.1`.
- Change: Handler returns early unless velocity control enabled. With factor `f`, offset input by `2*(0.1f − 0.1)*look`; then vanilla final `0.5*(v+offset)+0.85*look = 0.5v+(0.75+0.1f)*look`, exactly intended formula once.
- Why this way: Pre-image keeps velocity-control feature mathematically identical to author formula as final velocity. Alternative (delete handler entirely) rejected: removes factor setting effect.
- Risk: If vanilla 26.3 rocket tick reads input velocity more than ordinal-0 call, offset differs. Repo `ElytraFlightPhysics.rocket` and SuperFirework estimate both model single application, consistent with mixin.
- Verification: Traced mixin wrap targets, SuperFirework/ElytraTarget single-application prediction (`applyMode` then `rocket()`), algebra checked for factor above and below 1.

## FLY-03 — `vulcanLastGlideTick` never reset with other Vulcan state

- Files: `ElytraFly.java:954-975` (`resetVulcanState`), `ElytraFly.java:766-785` approx (`onWaterTravel` guard), `ElytraFly.java:173` approx (field)
- Problem: `resetVulcanState` cleared buffers/tick/speeds/correction cooldown but not `vulcanLastGlideTick`. Guard in `onWaterTravel`: skip when not fall-flying and last glide tick is initialized and `tickCount - vulcanLastGlideTick > 2`. Across world change, new `LocalPlayer.tickCount` restarts near 0 while stale tick from old session is large, difference negative, guard does not skip — water drag reduction could apply while not gliding for whole new session until next glide overwrites field. `resetRuntimeState` (player==null path) also missed it; only `onDisable` cleared it.
- Change: Added `vulcanLastGlideTick = Integer.MIN_VALUE;` in `resetVulcanState`.
- Why this way: Single reset point already invoked on null player, mode switch, tick discontinuity, and motion-inactive. Alternative (clear only in `resetRuntimeState`) rejected: misses tick-discontinuity path in `onElytraTravel`.
- Risk: Mid-session tick discontinuity now also forgets recent-glide window for water travel; that is correct, tick values across discontinuity are not comparable.
- Verification: Read `onWaterTravel` guard and all `resetVulcanState` callers (`resetRuntimeState`, `resetModeState`, `onTick` inactive check, `onElytraTravel` discontinuity).

## FLY-04 — EntityControl no-fall ground controller survives dismount/world change

- Files: `EntityControl.java:338-358` (`onGameTick`), `EntityControl.java:314-331` (`onVehicleGroundState`, `event.setOnGround(true)` path), `VehicleFallGroundController.java:28-69` (read-only)
- Problem: `onGameTick` reset tracked mount/animal, buffers, water-jump state on vehicle null/change, but not `fallGroundController`. Controller keys state by vehicle identity plus `previousY`/`accumulatedFall`. Remounting same mount after dismount/world change reuses stale `previousY`: delta against new Y can be large, feeding `accumulatedFall` (already up to RESET_DISTANCE from prior ride) into immediate `shouldSpoof == true`, emitting one `onGround=true` vehicle packet while actually falling — or latching `unsafe`. Guard in `onVehicleGroundState` only resets when returned vehicle mismatches current mount, which remount of same object passes.
- Change: `fallGroundController.reset()` in both null-vehicle branch and vehicle-change branch of `onGameTick`.
- Why this way: Uses existing lifecycle reset point beside other per-vehicle state. Alternative (reset inside `shouldSpoof` on tick jump) rejected: controller is outside owned slice and tick jumps also occur on correction teleports within a ride.
- Risk: First legit spoof after remount delayed by one RESET_DISTANCE accumulation cycle — same as fresh mount behavior before this change.
- Verification: Read controller state machine (identity check at `:33`, delta/accumulate `:38-69`), `onDisable` already resets, `onVehicleCorrection` resets only on correction packets.

## FLY-05 — WindJump queued use and tick fields survive world change

- Files: `WindJump.java:140-146` (`onTick` null branch), `WindJump.java:278-303` approx (`onSync` execution), `WindJump.java:418-430` approx (`queueBestWindChargeUse`), `WindJump.java:545-550` approx (`isRecentJump`)
- Problem: `onTick` returned early on `player == null || gameMode == null` without clearing `pendingUse`, `nextAllowedUseTick`, `lastJumpAge`. All compare against `player.tickCount`, which restarts in new world: stale `pendingUse.expireAge` never expires (`tickCount > expireAge` false for long), stale `nextAllowedUseTick` can block queueing or discard pending, stale `lastJumpAge` makes `tickCount - lastJumpAge` negative so `isRecentJump` stays true. `onDisable` cleared fields, world change without disable did not.
- Change: Null branch now clears all three fields before returning.
- Why this way: Mirrors `onDisable` clearing at existing early-return boundary. Alternative (store player identity in `PendingUse`) rejected: larger change, fields still stale for cooldown/jump-age paths.
- Risk: Queued wind charge use at exact disconnect moment dropped instead of firing after rejoin — intended, rotation/slots belong to old session.
- Verification: Read queue/execute paths: `pendingUse` single-slot guarded (`:418-430`), executed only in `onSync`, cooldown set on successful use (`:314` approx). No burst found: execute clears pending before use, `nextAllowedUseTick` gates requeue 10 ticks.

## Investigated, no change

- `SuperFirework.java`: GRIM mode transforms input velocity once; ElytraTarget prediction applies same transform then `ElytraFlightPhysics.rocket` once. Quadrant boost math bounded `0..1` factor (`1.0..1.3`). No provable packet or tick inconsistency in slice.
- `EntityFlight.java` / `EntityControl.java` Vulcan burst/speed tuning (buffers, caps, `boatFloatingTicks`, pulse spacing): constants are server-check tuning, not provable defects from code alone per CONTRIBUTING anticheat evidence policy. Left untouched.
- `ElytraFly` PACKET mode MOTION tick skipping (`player.tickCount % 3`) and EntityControl `setOnGround(true)` spoof design itself: intentional blatant features; only stale-state feeding them fixed above.

## Unverified

- Live flight feel, velocity envelopes, and server/anticheat acceptance cannot be verified statically; no build or in-game run performed (coordinator compiles wave).
- Whether vanilla 26.3 `LocalPlayer` also emits START_FALL_FLYING on `startFallFlying()` transition (PACKET auto-start at `ElytraFly.java:649` sends manual packet after local start) — repo patterns conflict (`ElytraFly.java:265` comment says vanilla sends on legal jump edge; AttributeSwap/ElytraHelper manually send bounded retries). Not changed: duplicate-or-not depends on vanilla internals not readable in slice. Coordinator decision item.
- Whether STOP_FALL_FLYING action exists in 26.3 command packet enum (FLY-01 alternative rejected for this reason).
- Durability-exploit server efficacy after removing duplicate START packets (FLY-01).
- EntityFlight/EntityControl tuned burst budgets vs any specific anticheat thresholds — no evidence in repo, no claim made.