/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/**
 * Backend-neutral RHI facade, capability records and shared draw-support helpers.
 *
 * <p>{@link CombatantRhi} is implemented by the OpenGL and Vulkan backends; both expose
 * capability queries, resource managers, dynamic/persistent mesh backends and the advanced
 * shader surface used by compute, storage volumes and native pipelines. Draw commands borrow
 * views, samplers and buffer slices; resource lifetime is owned by the resource manager,
 * frame-graph pool, mesh arena or explicit persistent owner. Barriers lower to backend
 * synchronization for the active command stream and are not CPU completion fences. This layer
 * does not grant cross-thread access or prove device affinity for borrowed handles.</p>
 */
package combatant.client.render.engine.rhi;
