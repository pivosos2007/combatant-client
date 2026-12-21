/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/**
 * Declarative frame-graph contracts, dependency compilation and physical lifetime planning.
 *
 * <p>Resource keys carry logical identity, kind and lifetime. Pass contracts declare complete
 * accesses; the compiler emits ordered RAW/WAR/WAW dependencies without reordering or culling.
 * The physical planner aliases transient allocations only when intervals are disjoint and
 * descriptors are alias-compatible. {@link CombatantFrameGraph} owns scope materialization,
 * logical validity checks and backend barrier lowering through the active RHI; native
 * allocation and retirement belong to {@code FrameGraphPhysicalResourcePool} and the shared
 * retirement queue. Declarations and plans are CPU-side metadata and do not fence GPU work.</p>
 */
package combatant.client.render.engine.framegraph;
