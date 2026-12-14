---
name: swarm
description: >-
  Run a swarm improvement wave on Combatant from omp: dispatch parallel
  swarm-worker subagents over disjoint owned paths, each landing at most 6
  small evidenced fixes with a reasoning file, then coordinate-build once per
  wave. Use when the user says "swarm", "/skill:swarm", "swarm wave",
  "improvement iterations", or asks to fan out parallel fix workers on this
  repo. Workers are the project agent `.omp/agents/swarm-worker.md`; rules
  live in `docs/swarm/CONTEXT.md`; done work is recorded in
  `docs/swarm/LEDGER.md`.
---

# Swarm (coordinator)

You are the coordinator. Workers edit code; you own slicing, integration,
the single build per wave, and the ledger. Never make workers build.

## Before dispatch

1. Read `docs/swarm/CONTEXT.md` and `docs/swarm/LEDGER.md` in full.
2. Confirm worktree + branch (`git status --short --branch`). Record both in
   the wave header you add to `LEDGER.md`. Other workers edit this same
   worktree concurrently — uncommitted changes from before the wave are the
   user's; never stash, revert, or commit them.
3. Map slices before spawning: partition the target area into disjoint owned
   paths (`src/main/java/combatant/client/config/**`, one feature package,
   one render subsystem, …). Shared-file fixes go to exactly one slice.
   Localization files belong to at most one slice per wave.
4. Drop any slice whose only candidate improvements are already in
   `LEDGER.md`. Re-grep the current tree before re-dispatching a slice that
   was done in another worktree — the ledger says where each fix landed.

## Dispatch

- One batched `task` call, one item per slice, `agent: "swarm-worker"` on
  every item. Fan genuine slices in parallel; never serialize independent
  slices, never pad with empty ones.
- Shared `context` for the batch: the hard rules from `docs/swarm/CONTEXT.md`
  (path ownership, no builds, no git mutations, no new dependencies, ≤6
  improvements, reasoning-file deliverable). Quote them; workers start blank
  and cannot see this skill unless you pass it.
- Per-item `task` (self-contained; workers have no conversation context):
  - `# Target` — owned paths (globs) and non-goals.
  - `# Change` — the one reasoning file path the worker must write:
    `docs/swarm/
NN-slice.md` (e.g. `docs/swarm/02-config.md`); ≤6 improvements, each small enough to review alone.
  - `# Acceptance` — observable result: reasoning sections per improvement, changed-file list, explicit Unverified list, "Needs coordinator" section for out-of-slice fixes.
- Set `solutionSpace` honestly: open-ended slices state the cause/design is open; bounded slices name the exact defect.

## After the wave

1. Run the single coordinator build once (`gradlew.bat compileJava` on Windows). Fix breakage caused by slicing (cross-slice signature, duplicate work) as coordinator; never hand a broken tree back to workers to rebuild.
2. Read every reasoning file. Spot-check at least one claim per worker against the tree (`grep` the cited lines).
3. Append the wave to `docs/swarm/LEDGER.md`: wave header (date, worktree, branch, slices) plus one `- ID — title (wave N, reasoning-file)` line per landed improvement. Cross-slice fixes a worker flagged land here as coordinator items, not silently dropped.
4. Report: slices dispatched, IDs landed, reasoning files, build result, unverified items. Never commit unless the user asks.

## Entry points

- `/swarm [target]` and alias `/swarmfficial [target]` — project extension `.omp/extensions/swarm.ts`; sends the coordinator prompt above into this session. Coordinator-only: refused inside subagents.
- `swarm_status` tool — read-only: CONTEXT/LEDGER presence, landed IDs, reasoning files. Call it before mapping slices.
- Saying "swarm wave" in prose loads this skill the same way.