/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/**
 * OpenGL and Vulkan backend implementations of the Combatant RHI.
 *
 * <p>The backends own native device resources, capability queries, descriptor/sampler lowering,
 * pipeline state, compute dispatch, storage volumes and barrier translation behind the shared RHI
 * contracts. They are selected by the active RenderPearl device/backend; callers must not mix
 * handles or borrowed views across backend lifetime changes. Backend-specific validation and
 * capability fallbacks are documented in the implementing classes; standalone GL/Vulkan paths
 * remain isolated from external renderer compatibility hooks.</p>
 */
package combatant.client.render.engine.rhi.backend;
