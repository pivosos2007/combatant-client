# Wave 1 movement slice (W2Movement)

Scope: gravity/motion packet contracts in NoFall, Velocity, Speed, Step, ReverseStep, Timer, AirJump, AntiVoid.
Baseline used for every fix: vanilla sends one ServerboundMovePlayerPacket per tick while alive, with
onGround taken from physics (see LocalPlayerMixin sendPosition/frozen handling and the freecam comment there:
extra/missing move packets per tick are what BadPackets-style checks key on). A change below was made only
where the code itself proves a contract violation independent of any particular anticheat's thresholds.

## MOV-01 — NoFall GROUD_SPOOF: fold spoof into the vanilla packet instead of sending a second one first

- Files: NoFall.java:170-171 (removed GameTick send), NoFall.java:252-258 (new onPacketSend case)
- Problem: On GameTick (start of client tick, before the player tick) GROUD_SPOOF sent
  `ServerboundMovePlayerPacket.StatusOnly(true, ...)` whenever a dangerous fall was detected. Vanilla then
  sent its own move packet later in the same tick with the real onGround=false. Server received, within one
  tick: onGround=true (extra packet, no position), then onGround=false at the falling position. Two move
  packets in one tick, and the spoofed value never survives into the position-carrying packet — the opposite
  of the module's stated intent. The same file already mutates the in-flight packet for VULCAN/NO_GROUND via
  ServerboundMovePlayerPacketAccessor at PacketEvent.Send (ConnectionMixin fires it at HEAD of send).
- Change: Removed the GameTick send. Added a GROUD_SPOOF case in onPacketSend that sets onGround=true on the
  vanilla packet being sent when isDangerousFall(player). Exactly one move packet per tick, carrying the
  spoofed flag at the real falling position. Falls through the existing shift-key guard unchanged, matching
  the old GameTick guard.
- Why this way: Reuses the file's own established accessor pattern (VULCAN case). Rejected: keeping the extra
  packet but moving it after the vanilla packet — there is no hook point ordering guarantee, and a second
  StatusOnly same-tick is still two move packets in one tick.
- Risk: isDangerousFall is now evaluated at packet-send time instead of tick-start; fallDistance/velocity only
  grow during the fall, so the predicate can only become true earlier relative to that tick's packet, not
  spuriously false. MLG/other modes untouched.
- Verification: Read onPacketSend fully (shift-key early return, ensureMovePacket/rememberMovePacket order:
  rememberMovePacket still runs after the switch). Grepped: no remaining StatusOnly send in NoFall.

## MOV-02 — NoFall PACKET_JUMP LANDING: dead branch, landing spoof could never fire

- Files: NoFall.java:259-265 (removed recompute), NoFall.java:173 (GameTick tracking kept)
- Problem: onPacketSend PACKET_JUMP case first executed
  `packetJumpFalling = !player.onGround() && player.fallDistance > threshold`, then tested
  `packet.isOnGround() && packetJumpFalling` for the LANDING spoof. The landing packet has onGround=true
  precisely because the player just landed, i.e. player.onGround()==true at send time, so the recompute
  always forced packetJumpFalling=false and the LANDING branch was unreachable dead code. The tracked value
  from GameTick (set while airborne at tick start, before physics lands the player) was correct but was being
  overwritten in the same handler that consumed it.
- Change: Removed the recompute in onPacketSend; the LANDING check now consumes the GameTick-tracked state.
  Added a comment stating the invariant (tracked airborne, consumed on the landing packet, cleared after use
  and on next GameTick when onGround).
- Why this way: Single source of truth for the falling state (GameTick, which also drives FALLING timing).
  Rejected: recomputing from packet fields (packet carries no fallDistance) or tracking last-tick fallDistance
  separately (duplicates GameTick state).
- Risk: If the module is enabled mid-fall, GameTick sets the flag on the first tick before any packet is sent
  (START_CLIENT_TICK precedes the player tick), so no landing spoof is lost. If the player lands without the
  packet handler seeing onGround=true (should not happen; vanilla sends onGround from physics), GameTick
  clears the flag next tick via the existing onGround reset.
- Verification: Traced GameTick PACKET_JUMP case (recomputes packetJumpFalling each start tick while airborne,
  clears on onGround) and both onPacketSend uses. Grepped remaining assignments.

## MOV-03 — Velocity GRIM_2344: four identical move packets in one event became one

- Files: Velocity.java:649-654 (single sendFullMovePacket), setting field removed (was :134)
- Problem: handleGrim2344 cancelled the velocity packet, then looped `sendFullMovePacket(player())` 4 times
  (default setting) with identical arguments and no state change between iterations — player position/rotation
  cannot change inside a synchronous packet handler. Server received 4 byte-identical PosRot packets in one
  tick, violating the one-move-packet-per-tick vanilla contract for zero additional information.
- Change: Send the full-move packet exactly once. Removed the grim2344_alternative_bypass setting and its
  repeats logic (clean cutover; grep showed no other references).
- Why this way: The single packet still performs the intended "confirm current position after cancelling the
  velocity" step. Rejected: keeping repeats but spacing them across ticks — that changes the mode's timing
  semantics speculatively and needs live-server proof (listed under Unverified).
- Risk: If some server genuinely required N confirmations, GRIM_2344 may flag more now; but 4 identical
  same-tick packets are provably non-vanilla, so the burden of proof was never met either way. Config key
  removal: unknown/removed settings are tolerated by the config loader pattern used elsewhere (verify at
  compile/load by coordinator).
- Verification: Grepped grim2344AlternativeBypass across src — only the field and the loop referenced it.
  sendFullMovePacket/sendStopDestroyBlock still called once each, order preserved.

## MOV-04 — Velocity: delayed incoming packets were dropped on disable

- Files: Velocity.java:190-194 (onDisable flush), Velocity.java:852-870 (flushDelayedPackets)
- Problem: Modes with delay (LAG etc.) queue incoming velocity packets in delayedPackets and replay them via
  processDelayedPackets after N ticks. onDisable called resetState() which cleared the queue unresolved:
  packets the server had already sent (knockback the server believes applied) were silently discarded, while
  BlinkManager-queued incoming packets were flushed in the very same onDisable. Client/server motion desync
  created by toggling the module off mid-delay.
- Change: onDisable now calls flushDelayedPackets() after the Blink flush and before resetState(). It mirrors
  processDelayedPackets' guards (drop only when player/level/connection changed — old-connection packets must
  not apply to a new world), posts Receive events, and delivers non-cancelled packets via handleIncomingPacket,
  exactly like the normal replay path. Own handlers cannot re-cancel: Module.setEnabled sets enabled=false
  before onDisable (Module.java:798 vs :824), and onPacket early-returns when !isEnabled().
- Why this way: Reuses the existing replay semantics instead of inventing a second delivery path. Rejected:
  delivering directly without the Receive event — other modules (Blink/PingSpoof) rely on seeing incoming
  packets; processDelayedPackets posts the event for the same reason.
- Risk: Packets held for many ticks apply at their (stale) protocol point on disable; that is identical to
  what the delay mechanism already does when the timer expires naturally. Connection-change guard prevents
  cross-world application.
- Verification: Read processDelayedPackets/handleIncomingPacket, Module.setEnabled ordering, and the delayed
  queue's add path (isOriginal gate in onPacket dispatcher).

## MOV-05 — Timer GRIM: withheld pings were never answered; now held and ponged

- Files: Timer.java:121-156 (heldPongs, flushHeldPongs, flushOneHeldPong), Timer.java:321-337 (ping hold),
  flush points Timer.java:181 (onDisable), :256-260 (tickModes drain/mode switch), :286 (boost start),
  :325 (25s pass-through), :340 (setback position), :373 (GRIM velocity setback)
- Problem: In GRIM mode, onPacketReceive cancelled every ClientboundPingPacket while charging energy
  (setbackAge > 2000ms) and nothing ever sent the matching ServerboundPongPacket for those ids. The packet
  handler ran at ConnectionMixin Receive HEAD with cancellable=true, so vanilla's own pong reply (sent by the
  packet listener when the ping is handled) never happened. Unlike PingSpoof (QueueController.flushAll on
  disable) and BlinkManager (flushQueuedTransactionBarrier), Timer had no release path at all: an unbounded
  set of server transactions was left permanently unanswered for as long as the module stayed enabled —
  a ping-correlation break readable directly from the code, independent of any anticheat.
- Change: Record each withheld ping id in heldPongs before cancelling. Answer them (ServerboundPongPacket(id),
  same constructor PingSpoof uses) at every point the energy-charge ends: module disable, switching out of
  GRIM mode, the moment GRIM boosting actually starts (tickTimer > 1), the existing 25s pass-through reset,
  and both setback handlers (position correction / GRIM velocity). Additionally drain one held pong per tick
  in GRIM mode so the outstanding set cannot grow without bound while stationary at full energy and the
  eventual flush is not a huge same-tick burst.
- Why this way: PingSpoof's QueueController is the repo's existing held-packet pattern (hold + flushAll on
  disable, flushHeldPongs when delaying ends); this mirrors it locally without depending on PingSpoof being
  enabled. Rejected: not cancelling the ping at all — the stationary-energy-charge behaviour is the mode's
  designed mechanic, and only the missing pong was the provable defect. Rejected: flush-all every tick —
  vanilla answers at most one ping per arrival; one-per-tick drain matches that rate.
- Risk: Pongs are now answered late (by ticks to seconds). Whether a given server tolerates that delay, and
  whether the boost-start burst (all currently held ids in one tick) trips correlation checks, cannot be
  proven from code — see Unverified. Worst case the mode flags the same way it does today; the unanswered-
  forever state is strictly worse and is removed. Queue is synchronized because Receive can run off the
  client thread; flush paths null-check the connection (disconnect drops the debt with the connection).
- Verification: Read ConnectionMixin Receive dispatch (cancel suppresses listener handling), PingSpoof
  QueueController (flushAll/flushHeldPongs precedent, ServerboundPongPacket(int) shape), BlinkManager barrier
  flush, AntiCheatDetect's ping.getId() usage. Traced every cancel site in Timer (only the GRIM ping branch).

## MOV-06 — AntiVoid: lastSafe position survived a player/level swap

- Files: AntiVoid.java:54-55 (trackedPlayer/trackedLevel), AntiVoid.java:86-91 (reset on swap), lifecycle resets
- Problem: lastSafe was cleared only when mc.player/mc.level were null or on enable/disable. On a dimension
  change or respawn where the client tick sees the new LocalPlayer/ClientLevel without an intervening null
  tick in this module, SETBACK mode could teleport the player to lastSafe coordinates captured in the previous
  world (player.setPos(lastSafe) in the act branch), and LAUNCH trigger bands were evaluated against stale
  state. Speed already guards this exact pattern with trackedPlayer/trackedLevel + resetState on swap
  (its onGameTick), so AntiVoid was inconsistent with the module family's lifecycle handling.
- Change: Track the player/level pair the safe position belongs to; clear lastSafe/cooldown whenever either
  reference changes, and reset the trackers in onEnable/onDisable/null branches.
- Why this way: Mirrors Speed's existing guard instead of listening for a world-change event this module does
  not otherwise use. Rejected: WorldChangeEvent handler — AntiVoid has no such subscription today and the
  reference-pair check covers respawn (new LocalPlayer), dimension change (new ClientLevel), and reconnect.
- Risk: None to the normal path — references are stable while the world is unchanged, so lastSafe tracking is
  byte-identical. One extra field comparison per tick.
- Verification: Read AntiVoid.onTick fully including the existing null branch (kept, trackers also cleared
  there) and Speed's trackedPlayer/trackedLevel guard for the pattern being mirrored.

## Unverified (needs live-server proof; intentionally not changed)

- Speed autoJump (NCP / VULCAN_286 / VULCAN_288 modes): handle* calls jumpFromGround() on GameTick, while
  Speed's own bhop handler documents that a jump needs the input packet's jump flag (Simulation-style check)
  and routes through MovementInputEvent. Counter-evidence: NCP explicitly overwrites vy=0.4 after autoJump and
  MATRIX_7 sets vy directly, i.e. these modes are tuned around velocity-only jumps for older checks. Which
  behaviour a given server flags is not decidable from code; changing tuned vy values speculatively was rejected.
- Speed VULCAN_GROUND_286 packet Y +0.005 mutation and forced vy=0.005/tick packet handler: by-design per its
  comments; needs live timing proof.
- Step INSTANT/LEGIT and ReverseStep VULCAN_297 / Speed vulcan297 sequences: multiple move/velocity packets
  per tick and hard-coded motion tables are the modes' designed simulation mechanism. Unlike MOV-03 the sends
  are separated by tick/physics state changes, so "duplicate" cannot be proven from code alone.
- NoFall PACKET_JUMP FALLING timing: extra spoof packet per airborne tick is by design; whether servers count
  it as a duplicate move packet needs live proof. (LANDING became reachable via MOV-02; its server-side effect
  is likewise unproven.)
- MOV-05 flush burst at GRIM boost start and delayed-pong tolerance per server: needs live-server proof.
- Velocity GRIM_2344 removing the 4x repeat (MOV-03): if a target server actually keyed on repeat count, that
  requirement is not evidenced anywhere in the repo; needs live proof either way.

## Needs coordinator

- None blocking. MOV-03 removes config key velocityGrim2344AlternativeBypass; lang files were not touched
  (forbidden this wave) — if a locale entry for grim2344_alternative_bypass exists it is now orphaned and can
  be dropped with the lang window. No new strings added.
