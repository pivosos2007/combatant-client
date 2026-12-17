/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Face-culling selection for native graphics primitives. Front and back are determined
 * by the backend's effective winding convention, not by the camera direction or vertex
 * normals. Vulkan explicitly selects clockwise front faces; the current OpenGL raster
 * setup changes the culled face and enable state without changing the front-face winding.
 * This policy does not modify mesh indices or establish a portable winding convention.
 */
public enum AdvancedCullMode {
    /** Disables face culling. */
    NONE,
    /** Discards back-facing primitives. */
    BACK,
    /** Discards front-facing primitives. */
    FRONT
}
