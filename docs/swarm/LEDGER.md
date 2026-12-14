# Swarm ledger — Combatant client improvement iterations

Coordinator appends one wave header per wave (date, worktree, branch, slices)
plus one `- ID — title (wave N, reasoning-file)` line per landed improvement.
Workers read this file first. Never redo an improvement listed here.

## Wave 0 — 2026-12-14 — swarm integration

Worktree: this repo root. Branch: `26.3` (tracking `fork/combatant-overhaul-26.3`).
Slices: none dispatched. Integration only: skill `.omp/skills/swarm/SKILL.md`,
agent `.omp/agents/swarm-worker.md` (model `openrouter/meta/muse-ember-1.1:free:max`),
extension `.omp/extensions/swarm.ts` (`/swarm`, `/swarmfficial`, `swarm_status`),
rules `docs/swarm/CONTEXT.md`, this ledger.

## Wave 1 - 2026-12-14 - antigravity anticheat compatibility

Worktree: this repo root. Branch: `26.3` (tracking `fork/combatant-overhaul-26.3`).
Slices: W1 detection (coordinator-taken, 3 worker 401 failures), W2 movement/gravity, W3 elytra flight, W4 rotation/onGround, W5 placement, W6 packet timing.
Coordinator build: compileJava + compileTestJava + targeted tests green (AntiCheatFingerprintTest, BlinkManagerTest, ClientAntiCheatCompatibilityTest). Timer.java HTML-entity corruption from worker edits repaired by coordinator.
- DET-1 - Ping rate measured over observation window, idle tail no longer dilutes RANDOM_ID_PINGS to UNKNOWN (wave 1, W1-detection.md)
- MOV-01 - NoFall GROUD_SPOOF folds spoof into vanilla packet, extra StatusOnly dropped (wave 1, 02-movement.md)
- MOV-02 - NoFall PACKET_JUMP recompute killing landing flag removed (wave 1, 02-movement.md)
- MOV-03 - Velocity GRIM_2344 four duplicate PosRot sends become one, bypass setting removed (wave 1, 02-movement.md)
- MOV-04 - Velocity flushes delayed incoming packets on disable instead of dropping (wave 1, 02-movement.md)
- MOV-05 - Timer GRIM held ping ids ponged with 1/tick drain, no permanently unanswered transactions (wave 1, 02-movement.md)
- MOV-06 - AntiVoid resets lastSafe on player/level swap (wave 1, 02-movement.md)
- FLY-01 - ElytraFly redundant START_FALL_FLYING sends removed (stop-branch contradiction, per-tick while already gliding) (wave 1, 03-flight.md)
- FLY-02 - ElytraFly firework handler no longer double-applies vanilla rocket formula (wave 1, 03-flight.md)
- FLY-03 - ElytraFly vulcanLastGlideTick reset with other Vulcan state (wave 1, 03-flight.md)
- FLY-04 - EntityControl no-fall ground controller cleared on dismount/world change (wave 1, 03-flight.md)
- FLY-05 - WindJump queued use and tick fields cleared on world change (wave 1, 03-flight.md)
- ROT-01 - FULL packet-critical packets carry sent rotation, not camera rotation (wave 1, 04-rotation.md)
- ROT-02 - Criticals NO_GROUND rewrite no longer flips grounded packet on jump-input guess (wave 1, 04-rotation.md)
- ROT-03 - KillAura attack validation uses sent rotation, not stale rotation (wave 1, 04-rotation.md)
- ROT-04 - MaceKill ground-return queued after attack with onGround correct (wave 1, 04-rotation.md)
- ROT-05 - JumpReset Integer.MIN_VALUE sentinel overflow fixed, jump fires (wave 1, 04-rotation.md)
- PLC-01 - AirPlace click cursor on named UP face, visibility+reach gated (wave 1, 05-placement.md)
- PLC-02 - Scaffold edge-point score in world frame (eyePos), not local offset (wave 1, 05-placement.md)
- PLC-03 - ScaffoldTargetFinder plan test uses support shape bounds, not unit cube (wave 1, 05-placement.md)
- PLC-04 - AccuratePlacementPressLedger reset re-baselines instead of re-registering queued press (wave 1, 05-placement.md)
- TIM-01 - Blink pulse/limit release paced 2 moves/tick FIFO instead of flush-all burst (wave 1, 06-timing.md)
- TIM-02 - Blink per-tick outgoing count without stream allocation (wave 1, 06-timing.md)
- TIM-03 - Blink renderWorld fetches queued positions only when trail renders (wave 1, 06-timing.md)
- TIM-04 - PingSpoof documented max hold corrected to 1200 ms (delay+jitter) (wave 1, 06-timing.md)
