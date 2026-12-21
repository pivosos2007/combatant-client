/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

/**
 * Native graphics handle used by the indexed indirect draw API, including SSBO vertex fetch.
 * This interface does not represent hardware mesh or task shaders. GL and Vulkan also
 * implement it for patch handles; the actual topology is determined by {@link #controlPoints()}.
 */
public interface RhiMeshPipeline extends RhiPatchPipeline { }
