# Comparable Rendering Captures

This guide defines repeatable scenes and commands for comparing rendering cost between two
Combatant builds on the same machine. It uses only the existing development profiler, debug HUD
and frame/resource statistics. It does not add a second profiling system.

## Capture prerequisites

- Use `buildDev` and install the single Combatant JAR from `build/libs` in the instance's `mods`
  folder. Leave profiler JVM arguments empty. The dev-only Fabric pre-launch entrypoint loads
  the embedded agent with a short-lived Java helper before renderer initialization. It needs a
  Java 25 runtime with `jdk.attach` and dynamic agent loading enabled. If attachment fails,
  the client continues without profiling and reports the failure in the launcher log.
- Keep the same GPU, driver, operating system, Java runtime, client JAR comparison pair, Sodium
  version, resource packs, display resolution, window mode, GUI scale, render distance, graphics
  quality preset, client config and world between the two builds.
- Keep Iris disabled for the base comparison. Capture OpenGL and Vulkan in separate passes; never
  combine results from different backends in one table.
- Leave `debug` at its normal value for captures. Enable `debug: render_thread` (or `all`) only for
  the separate debug-HUD scene; the HUD and extra logging change frame cost.
- Before the first capture run `@profiler status` and confirm it is idle with an empty report queue.
  Do not start another capture until `@profiler status` shows `reportQueue=0`.
- Wait for the main menu intro animation and shader/descriptor warm-up to settle before measuring.
  Run each scene three times and compare medians; keep the raw `.jfr` and generated reports.
- Captures are written under `combatant/profiling/`. Each capture produces its own JFR file and
  generated sidecar reports. A capture with `jdk.DataLoss` or a non-zero `reportQueue` at stop is
  not comparable and must be repeated.

## Exact scenes

Use the same fixed camera and settings for both builds. Scene identifiers below are referenced by
the command table.

| Scene | Setup | Action during capture |
| --- | --- | --- |
| `menu-idle` | Combatant main menu, intro finished, cursor parked outside every navigation row and button. | Hold still for 10 seconds or 600 frames. |
| `menu-hover` | Same as `menu-idle`. | Move the cursor once over each of the seven primary navigation rows from top to bottom (0.5 s per row), then move it off all rows. |
| `modules-idle` | Open ClickGUI from the main menu, select the Modules section, default layout and filters, cursor on a neutral header area, no tooltips. | Hold still for 10 seconds or 600 frames. |
| `modules-interact` | Same as `modules-idle`. | Scroll the module list three notches, hover three setting rows in one open module panel, open and close that panel, then return to idle. |
| `world-clean` | Singleplayer superflat, noon, clear weather, fixed position and view direction, FOV 90, all Combatant visual modules off, Iris and shaderpacks disabled. | Hold still for 10 seconds or 600 frames. |
| `world-effects` | Same world and camera as `world-clean`. Run `@toggle reimaginedvisual on`, `@toggle postfx on` and `@toggle targetesp on`; target one nearby entity in view. | Hold still for 10 seconds or 600 frames. |
| `world-postfx-off` | Same as `world-effects`, then run `@toggle postfx off` and wait one frame. | Hold still for 10 seconds or 600 frames. |
| `world-tta-modes` | Same world and camera as `world-effects`. Set TAA and FXAA through the existing visual settings: first TAA off, then TAA on with FXAA off and sharpness 0.4, then FXAA on with TAA on. | Hold still for 600 frames in each mode, one capture per mode. |
| `world-water` | Same world, camera at a fixed shoreline position looking across water, WorldTweaks configured with the owner comparison settings. | Hold still for 600 frames; repeat just below the surface and after returning above water. |
| `reload-modules` | Same as `modules-interact`; start the capture before triggering a resource reload. | Trigger F3+T once, wait for reload completion, then hold idle for the remaining frames. |
| `resize-effects` | Same as `world-effects`; start the capture at 1280x720. | Resize the window to 1920x1080, then 2560x1440, then back to 1280x720, holding each size for about 60 frames. |

For `world-effects`, `world-postfx-off` and `world-tta-modes`, use the same entity, camera, time and
weather, and toggle only the named module or setting. Do not move the camera during a capture.

## Commands and metrics

Run these commands in client chat. Command arguments are whitespace-separated in the order shown.
`status`, `trigger` and `stop` operate on the active capture.

| Metric | Command | Output |
| --- | --- | --- |
| CPU samples, allocations, GC pauses | `@profiler overview 30` | JFR profile recording (`overview-*.jfr`); extract `jdk.ExecutionSample`, `jdk.NativeMethodSample`, `jdk.ObjectAllocationInNewTLAB`, `jdk.ObjectAllocationOutsideTLAB`, `jdk.ObjectAllocationSample`, `jdk.GCPhasePause` with `jfr print`. |
| CPU spans, frame spans and GPU calls together | `@profiler trace combatant.client - 16 200000 20 600 all 64` | `*.calls.tsv`, `*.spans.tsv`, `*.methods.tsv`, `*.tasks.tsv`, `*.frames.tsv`, `*.gpu-queues.tsv`, `*.js.tsv`, `.cpuprofile` files and dependency/causal reports. |
| UI command and layout method counts | `@profiler trace combatant.client.render.engine - 16 200000 20 600 off` | `*.methods.tsv` and `*.spans.tsv` counts by method, including UI recording, layout engine and resource-pool calls; `*.frames.tsv` frame intervals from the same capture. |
| Native draw counts and GPU intervals | `@profiler draws 600 20 200000` | `*.draws.tsv` (grouped native calls and known logical draws), `*.frames.tsv`, `*.calls.tsv` (per-call timings, pass and pipeline names), `*.gpu-queues.tsv`. |
| V8 execution and native/JS transport | `@profiler js 600 20 64 gpu` | `*.js.tsv` (wall/CPU/setup/teardown nanoseconds, profile status, samples), `*.cpuprofile` files, plus `*.calls.tsv` and `.frames.tsv` when GPU mode is enabled. |
| Slow-frame trigger capture | `@profiler arm combatant.client 16 10 5 120 gpu 200000 8 64 0` | Arms a capture when a presented frame interval reaches 16 ms: 10 s pre-trigger history, 5 s post-trigger recording, 120 s arm timeout, GPU capture, 200000 event budget, depth 8, 64 JS profiles and no post-frame limit. Run the scene, or call `@profiler trigger` for a manual trigger. |
| Capture lifecycle | `@profiler status` | Shows state, active JFR path, transformer/bridge counters, report queue and last export result. |
| Stop current capture | `@profiler stop` | Stops and finalizes the active capture, restores instrumented classes and queues report export. |
| Debug HUD counters | Open F3 with `debug: render_thread` | `Combatant Engine` lines for 2D debug-renderer counters, `ui batch` / `ui batch frame` / `ui batch geom` counters and text MSDF counters. Take a screenshot; this scene is not mixed with JFR captures. |

The profiler command is development-only and is not present in release builds. `@profiler trace`
accepts smaller prefixes when only one subsystem is needed, for example
`@profiler trace combatant.client.render.engine.framegraph - 16 200000 20 600 off` or
`@profiler trace combatant.client.render.engine.renderer.ui.runtime - 16 200000 20 600 off`.
Keep the same prefix, depth, budget, duration, frame limit and GPU/JS flags on both builds.

### ClickGUI color drag

Warm up the same module and color picker once. Close the menu and hold the camera still.
Use the same frame limit and VSync settings on every run. Wait for the previous report to finish.

1. Run `@profiler trace combatant.client.features.gui.workspace - 2 1200000 40 0 off`.
   Spend eight seconds on each phase in order. Keep the menu closed, leave Modules idle,
   leave the expanded picker idle, drag continuously across saturation and brightness,
   then release and leave the picker open. Compare frame intervals and the cost of
   `mouseMoved`, `flushDrag`, `ModulePresentation.build` and `renderWorkspace`.
2. Run `@profiler trace combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime - 5 1200000 20 0 off`.
   Reopen the picker in the first five seconds, drag for ten seconds and leave it idle for five.
   Compare task dispatch and execution with `acceptCompleted`, `ensureLayout` and frame intervals.
   The trace covers all active script documents. Keep the HUD fixed. The same timing window
   on the first pass helps distinguish unrelated work. Treat queue timing as a partial measure
   of input delay. These traces do not measure display latency.

## Existing frame and resource counters

The following counters already exist in the renderer and are exposed to tests and in-process
diagnostics. They are frame-scoped or point-in-time snapshots, not chat commands; they must not be
used to claim live GPU measurements without a runtime capture.

| Area | Existing snapshot and key fields |
| --- | --- |
| UI commands | `UiStatsSnapshot` (`recordedCommands`, `compiledPasses`, `rhiDrawCommands`, `backendDrawCalls`, geometry merge/search counters, transient plan counters) and `UiFrameCostStats.Snapshot` (`recordedCommands`, `nativeClipCommands`, `tableUploads`, `distinctNativeClipDescriptors`, `nonemptyFlushes`, `emptyClipSkips`). |
| UI layout and scripting | `CachedUiScriptRuntime.FrameStatsSnapshot` (`bakeCalls`, `jsRenders`, `propPatchPasses`, `propPatches`, `boundsPatchPasses`, `boundsPatches`, `layoutPasses`, `snapshotNanos`, `queueWaitNanos`, `asyncRunNanos`, tracked comparisons/skips/dispatches). |
| RHI and GPU calls | `RhiStatsSnapshot` (draw/multi-draw/render-pass/pipeline counts, compute dispatches, storage volume counters, mesh upload bytes, dynamic arena bytes/reuses/retires/fences, pipeline breakdown). |
| Resources and memory | `RenderResourceStatsSnapshot` (`framebufferMemory()`, `readOnlyTables` reserved/payload/pinned/reusable bytes, transient counts, retirement counters/pressure, leak tracker count); `UniformAllocatorStatsSnapshot` (ring capacity/cursor/rotations/grows); `MeshBuilder.FrameStatsSnapshot` (allocations, reallocations, allocated bytes). |
| V8 and native memory | `UiScriptV8BackingMemory.Snapshot` (charged/grant/input/control/confirmed bytes), `UiScriptMemoryAdmission.Snapshot` (limit/reserved/pending/peak/denials), `UiScriptNativeMemory.Snapshot` (reserved/peak/shared/page bytes, allocation/release counts). |

For comparability, report the profiler capture kind, scene identifier, backend, resolution, build
identification and repeat count next to every metric. Separate CPU timings, GPU timestamp
intervals, allocation volume and frame intervals; do not add them into a single synthetic score.
Missing GPU timestamps or dropped events are reported as unavailable, never as zero.
