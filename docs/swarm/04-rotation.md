# Wave 1 — Rotation slice (W4RotationB)

Scope audited: `Criticals.java`, `JumpReset.java`, `KillAura.java`, `MaceKill.java`, `HitSelect.java`.
Rotation lifecycle read (not edited): `RotationManager.java`, `LocalPlayerMixin.java`, `ConnectionMixin.java`,
`CombatStrikeController.java`, `ProtocolAttackExecutor.java`, `AttackUtil.java`.

Packet-order baseline established from code: `LocalPlayerMixin.java:189` runs `RotationManager.runTickLifecycle()`
at `LocalPlayer.tick` HEAD (PRE → resolve `currentRotation` → POST, where KillAura attacks); the vanilla
`sendPosition()` movement packet is sent later in the same tick from `sendChanges`. `PacketEvent.Send` fires at
HEAD of `Connection.send` (`ConnectionMixin.java:146`), `PacketEvent.SendPost` at RETURN (`:161`). So packets
sent from a Send handler queue before the packet being sent; attack-before-this-tick's-movement-packet matches
vanilla wire order and was not "fixed".

## ROT-01 — FULL packet-critical packets carry camera rotation, not the sent (silent) rotation

- Files: Criticals.java:789-816
- Problem: `sendCriticalPacket` FULL branch built `PosRot` with `player.getYRot()/getXRot()` (camera).
  `beforeAttack` runs from `AttackUtil.performAttack` during KillAura's POST phase, after `RotationManager`
  resolved `currentRotation` but before `sendPosition`. With silent rotations active the queued crit `PosRot`
  carried camera yaw/pitch, then the same tick's vanilla packet carried `currentRotation` (see
  `LocalPlayerMixin.java:531-547`, which substitutes current/event rotation and unwraps yaw against server
  rotation). Two rotation-bearing move packets in one tick with different yaw — a combination the vanilla
  sendPosition path never produces. `RotationManager.onPacketSend` (-100) also recorded the camera packet as
  server rotation, poisoning the yaw-unwrap reference until the vanilla packet overwrote it.
- Change: FULL branch now sends `sentRotation(player)`: `RotationManager.getCurrentRotation()` if present,
  else last non-ZERO server rotation, else camera; yaw passed through `RotationUtil.withFixedYaw` against the
  server rotation exactly as `LocalPlayerMixin.combatant$eventSyncYaw` does; pitch clamped by `Mth.clamp`.
- Why this way: mirrors the vanilla packet's own rotation selection so crit packet and same-tick movement
  packet agree on rotation (only Y offset differs, which is the packet-crit mechanism). Rejected: sending no
  rotation (POSITION type) — changes configured packet type semantics and Vulcan mode forces FULL.
- Risk: if `currentRotation` is a smooth-return rotation rather than the attack rotation, crit packet now
  carries that (which is also what the vanilla packet sends that tick) — consistent by construction.
  `getCurrentRotation()` is already resolved by POST time in the KillAura attack path.
- Verification: read call path KillAura POST (`tryAttackPost`) → `CombatStrikeController.tryAttack` →
  `ProtocolAttackExecutor` → `AttackUtil.performAttack` → `Criticals.beforeAttack` →
  `performPacketCritical/performVulcan297Critical` → `sendCriticalPacket`; read `RotationManager` server
  rotation update on packet send and `LocalPlayerMixin` yaw substitution. No build run (coordinator compiles).

## ROT-02 — NO_GROUND rewrite flips grounded packets using a same-tick jump *input* guess

- Files: Criticals.java:445-451
- Problem: `onPacketSend` rewrote `onGround=false` when `!player.onGround() || lastJumpInputAge == tickCount`.
  `lastJumpInputAge` is set for any jump input in `onMovementInput` (Criticals.java movement-input handler,
  real and KillAura-smart paths), including airborne jump presses that do not execute a jump. If the player
  lands during that tick's `aiStep`, the vanilla packet carries `onGround=true` at ground Y; the rewrite
  flipped it to false. Vanilla `sendPosition` had already recorded its own `lastOnGround=true`, so subsequent
  idle ticks may send no correcting packet — server state stays airborne-at-rest while client stands grounded.
  The same condition also flipped grounded `PosRot` packets sent before `aiStep` (POST-phase manual packets),
  where the jump has not executed yet. When the jump does execute, the vanilla packet is already
  `onGround=false` with raised Y, so the rewrite was a no-op in the only case it was presumably aimed at.
- Change: rewrite only when `!player.onGround()` at send time — i.e. only correct a stale `onGround=true`
  packet while the client is actually airborne; grounded packets are never flipped.
- Why this way: preserves the only non-harmful effect (stale-true correction) and removes both harmful
  cases (landing flip, pre-jump flip). Rejected: tracking executed jumps via `PlayerJumpEvent` — after an
  executed jump the vanilla packet already carries false, so it cannot restore any useful effect.
- Risk: NO_GROUND mode's intended server-side lie on the jump tick is removed where it never applied to the
  vanilla packet anyway; attack gating in `shouldAttackForKillAura` (falling-state checks) is untouched.
  Whether NO_GROUND needs a different mechanism is listed under Unverified.
- Verification: traced tick order MovementInputEvent (`LocalPlayerMixin.java:347`, inside `aiStep` after
  `ClientInput.tick`) → vanilla jump/move → `sendChanges/sendPosition`; confirmed `PlayerJumpEvent` fires in
  `LivingEntityMixin.jumpFromGround` HEAD only on actual jump execution; checked `lastJumpInputAge` writers
  and its other reader (`hasJumpIntent`, still used).

## ROT-03 — KillAura attack validation falls back to stale or never-sent rotation

- Files: KillAura.java:578-627
- Problem: In `resolveAttackRotation`, NORMAL timing reused `lastRotation` whenever `lastAimEntityId` matched
  the target (no tick check — the ON_TICK branch in the same method does check `lastRotationTick`), and
  otherwise validated the attack against a freshly computed `findAttackRotation` result. SNAP timing likewise
  fell back to a fresh `findAttackRotation`. When `RotationManager.getCurrentRotation()` is null (smooth
  return finished, rotation cleared, or inventory-blocked resolve), neither fallback is ever transmitted that
  tick: `sendPosition` sends the camera rotation when there is no current rotation. `passesRaycast` then
  approves an attack against a rotation the server has not received and will not receive from that tick.
- Change: NORMAL and SNAP now fall back to `RotationManager.getServerRotation()` (the last rotation actually
  sent, ZERO sentinel treated as absent → camera rotation for SNAP, `null` → no attack for NORMAL, preserving
  the existing ElytraTarget ignore path). Stale-`lastRotation` reuse and the unsent fresh-rotation fallback
  are removed from those two branches.
- Why this way: server rotation is wire-consistent with what the server uses to evaluate the attack packet
  (attack precedes this tick's movement packet, matching vanilla order). Rejected: integrating the fresh
  rotation as a rotation target and attacking same tick — that would put a manual `PosRot` on the wire in
  addition to the vanilla packet the same tick (duplicate move packet, and vanilla `lastSent` state is not
  updated by manual sends).
- Risk: one-tick delay in edge cases where `currentRotation` is null but a fresh rotation exists (e.g.
  container screen open with `considerInventory`); attacks resume once a rotation is actually resolved/sent.
  ON_TICK branch untouched (see Unverified).
- Verification: read `RotationManager.update/resolveRotation/finishSmoothReturn` lifecycle, PRE→POST order in
  `runTickLifecycle`, `LocalPlayerMixin` rotation substitution in `sendPosition`, and all
  `resolveAttackRotation` callers (`tryAttackPost` only). Confirmed `findAttackRotation`/`lastRotation` still
  used by ON_TICK branch; no other readers of the removed NORMAL fallback.

## ROT-04 — MaceKill ground-return packet queued before the attack, with onGround=false at resting Y

- Files: MaceKill.java:39, MaceKill.java:57-64, MaceKill.java:84-87
- Problem: `onPacketSend` runs at HEAD of `Connection.send`, so all of `doCrit`'s spoof packets queued before
  the attack packet — including the final return `Pos` at the player's real (ground) Y with hardcoded
  `onGround=false`. Two defects: (1) the return landing packet reaches the server before the attack it is
  meant to follow, so server-side ground/fall state at attack time is the spoofed state in the wrong order
  relative to the module's own sequence; (2) after the attack, server `onGround=false` at resting Y persists
  because vanilla `sendPosition` suppresses packets when position/rotation/onGround are unchanged from its
  own (unspoofed) last-sent state — an idle grounded player sends nothing to correct it.
- Change: `doCrit` no longer sends the return packet; it sets `pendingGroundReturn`. A new
  `PacketEvent.SendPost` handler consumes the flag only when the sent packet is the `ServerboundAttackPacket`
  and queues the return `Pos` at the player's real position with `player.onGround()`.
- Why this way: SendPost (RETURN of `Connection.send`, `ConnectionMixin.java:161`) guarantees the attack
  packet is queued first while the pre-attack spoofs (up-teleport etc.) keep their HEAD ordering. Rejected:
  returning with `onGround=true` inside `doCrit` — still before the attack on the wire, changing the state
  the attack is evaluated under.
- Risk: if the attack packet's send is cancelled by another Send handler after MaceKill's handler ran, the
  flag is still consumed on SendPost and a return packet is sent without an attack — sequence remains
  up-teleport → return-to-real-state, no stuck airborne state. If the player disconnects between HEAD and
  SendPost, the handler's null checks drop the return (connection gone anyway).
- Verification: read `ConnectionMixin` HEAD/RETURN injection points and SendPost usage precedents
  (`SprintController`, `VulcanReachController`); traced nested-send ordering (spoof packets' SendPost events
  fire during HEAD but are filtered out by the `ServerboundAttackPacket` type check, and the flag is set
  after the spoofs). No build run.

## ROT-05 — JumpReset cooldown sentinel `Integer.MIN_VALUE` overflows, jump can never fire

- Files: JumpReset.java:53, JumpReset.java:60, JumpReset.java:124
- Problem: `lastJumpTick` initialized/reset to `Integer.MIN_VALUE`. `canJump` computes
  `player.tickCount - lastJumpTick` and rejects when the result is less than the cooldown setting.
  For any non-negative `tickCount` that subtraction overflows int range and wraps negative, so the
  cooldown test always rejects. `lastJumpTick` is only assigned after a successful jump, which requires
  `canJump`, so neither HURT_TIME nor PACKET trigger could ever fire until `tickCount` itself wraps.
- Change: sentinel replaced with `-1000000` at field init and in `onDisable`. `tickCount - (-1000000)`
  cannot overflow for realistic tick counts and always exceeds the max cooldown setting (40).
- Why this way: matches the existing guard style used for `lastJumpInputAge` in Criticals (`>= 0` checks
  an unset age) in effect, without adding a new branch to `canJump`. Rejected: `>= 0` guard on the
  subtraction — equivalent, but edits the hot predicate instead of the sentinel.
- Risk: after a successful jump `lastJumpTick` holds a real `tickCount` (non-negative), so all later
  cooldown math is unchanged. A player entity whose `tickCount` were somehow below the sentinel range
  would fail open for one jump; vanilla `tickCount` starts at 0 and only increases.
- Verification: arithmetic checked by hand for tickCount 0 and large values; traced both trigger paths
  (onTick HURT_TIME, onMovementInput PACKET) through `canJump` and the single assignment at
  JumpReset.java:116. No build run.

## Unverified

- ROT-02: whether NO_GROUND mode needs any packet rewriting at all to achieve its intended crit timing
  could not be proven from code; the removed grounded-flip was provably harmful/no-op on the vanilla
  packet, but the mode's design intent (server-side fall state before the executed jump lands) was not
  verified against a server. Flagged for coordinator if NO_GROUND regresses in-game.
- ROT-03: ON_TICK branch still validates against same-tick `lastRotation` (desired rotation) or a fresh
  `findAttackRotation` when the tick check misses; whether that rotation equals the smoothed
  `currentRotation` sent that tick depends on processors (e.g. AngleSmoothMode.NONE). Left unchanged;
  needs in-game or deeper processor tracing to prove.
- ROT-01: yaw unwrapping for the crit packet mirrors `LocalPlayerMixin`, but whether
  `RotationManager.getCurrentRotation()` values are already fixed near server yaw in all processor paths
  (smooth return, reset) was read statically only.
- ROT-04: server-side fall-distance/crit evaluation order for the reordered return packet was traced from
  client packet queue order only; no server was available to confirm mace damage behavior.
- Vanilla attack-before-movement-packet ordering: assumed vanilla-equivalent from mixin/code order; not
  compared against decompiled vanilla `Minecraft.tick`/`handleKeybinds` order in this session.
- HitSelect: audited, no provable rotation/onGround defect found. `blockedTicks` increment placement
  (onTick vs click time) may make the effective delay one tick longer than `maxDelay`, but the intended
  semantics are not stated tightly enough in code/docs to call it a defect. Its `Integer.MIN_VALUE`
  sentinel (`lastBlockTick`) overflows harmlessly (comparisons only reset the counter).
- JumpReset PACKET trigger thread hand-off (`packetHit` volatile, netty to client thread): reviewed,
  no ordering defect proven beyond ROT-05.