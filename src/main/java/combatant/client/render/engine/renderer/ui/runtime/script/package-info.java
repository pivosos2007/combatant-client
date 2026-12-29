/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/**
 * UI script loading, in-game compilation and execution.
 *
 * <h2>Performance rules</h2>
 * <ol>
 *   <li><b>Compile once.</b> Prefer {@code defineProgram(...)} exported as {@code program};
 *       otherwise keep {@code render(ctx)} pure. Compilation is cached and must only happen during
 *       load or reload, never in frame updates.</li>
 *   <li><b>Read only required inputs.</b> Bind values with {@code p.input(...)}; changed inputs
 *       re-evaluate only dependent fields. Do not read time/frame inputs in static fields.</li>
 *   <li><b>Keep structure stable.</b> Avoid deriving structure from fast-changing values; use
 *       runtime patches for hover, scroll, colors and animations.</li>
 *   <li><b>Preserve identity.</b> Keep keys stable, return the same root/specs for equal inputs,
 *       and avoid random values or timestamps in keys.</li>
 *   <li><b>Cache host props.</b> Rebuild props/view models only when state, theme, locale, size or
 *       animation revision changes.</li>
 *   <li><b>Avoid frame allocations.</b> Do not allocate maps/lists/snapshots in frame loops,
 *       per-node callbacks or patch writers.</li>
 * </ol>
 */
package combatant.client.render.engine.renderer.ui.runtime.script;
