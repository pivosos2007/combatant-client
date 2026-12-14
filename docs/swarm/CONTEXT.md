# Swarm context — Combatant client improvement iterations

Repo: this worktree (Combatant, Fabric client for Minecraft 26.3, Java 25, Gradle wrapper).
Branch/worktree: recorded by the coordinator in the wave header of `docs/swarm/LEDGER.md` for each wave. Do not assume a branch name; use `git status --short --branch` (read-only) if you need it.

## Hard rules (every worker)

1. **Path ownership.** Edit ONLY the paths your spec lists. Other workers edit other paths in this same worktree at the same time. Read anything, write only your slice. If a fix needs a change outside your slice, do not make it: describe it in your report under "Needs coordinator".
2. **No builds.** Never run `gradlew`, `gradle`, `javac`, or any build/test task. The coordinator compiles once after each wave and fixes breakage. Concurrent Gradle runs corrupt each other.
3. **No git mutations.** No commit, add, stash, checkout, reset, restore, clean, or worktree commands. Leave the working tree as your edits leave it.
4. **No new dependencies, no new repositories, no new config formats, no stubs.** No `TODO`, no placeholder, no "follow-up", no disabled-by-default fake feature.
5. **No unrelated refactors or reformatting.** Touch only lines your improvement needs.
6. **Follow repo policy.** Read `CONTRIBUTING.md` and `DOCUMENTATION_STANDARD.md` before editing. Comments must state verified contracts only; never restate code, never invent rationale, never add filler Javadoc.
7. **Localization.** Any new user-facing string goes through the existing localization path with an `en_us` entry; add `ru_ru` when you can do so accurately. Only the worker whose spec lists the language files may edit them.
8. **One improvement, one time.** Read `docs/swarm/LEDGER.md` first. Never redo an improvement already listed there. Never make two improvements that fix the same defect.

## What counts as an improvement

Real, evidenced problems only:

- correctness defects (wrong result, crash path, resource leak, lost state, race, off-by-one, wrong thread);
- performance in genuinely hot paths (per-frame, per-tick, per-event), with the allocation or work removed named;
- robustness at real boundaries (config load/save, addon lifecycle, network/server change, world change, resize, device loss);
- user-facing defects (broken input, clipped text, wrong scale, missing feedback, stale state);
- dead code that is provably unreferenced;
- API/doc defects where the documented contract is wrong or absent on a supported surface.

Not improvements: speculative infrastructure, defensive checks for states that cannot occur, style-only renames, "nice to have" abstractions, comment padding.

## Deliverables per worker

1. Code changes inside your owned paths.
2. A reasoning file `docs/swarm/NN-slice.md` at the path your spec names, one section per improvement:

## ID — one-line title

- Files: path:line, path:line
- Problem: concrete evidence read (file:line, call path, data)
- Change: what you changed
- Why this way: fix chosen and alternative rejected
- Risk: what could break; how you checked it cannot
- Verification: static checks run (callers read, references checked, lifecycle traced)

3. Final report: ID — title lines, reasoning file path, changed file list, explicit Unverified list, Needs coordinator items.

Budget: at most 6 improvements, each small enough to review alone. Fewer solid fixes beat speculative ones. If your slice has fewer than 6 real problems, report that and stop. State plainly what you could not verify; an unverified claim reported as verified is worse than an omitted improvement.