/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import net.minecraft.resources.Identifier;

/**
 * Logical declaration for a native compute pipeline. It identifies the shader resource
 * and its binding layout without loading, compiling or allocating a native pipeline.
 * Device support and layout limits are checked at pipeline creation. Both native backends
 * currently reject uniform-buffer slots because compute dispatch has no such binding list.
 *
 * @param label diagnostic label; null or blank selects the shader identifier as text
 * @param shader non-null compute shader resource identifier
 * @param resources declared native binding layout; null selects the empty layout
 */
public record ComputePipelineDescriptor(String label,
                                        Identifier shader,
                                        ShaderResourceLayout resources) {
    /**
     * Normalizes the diagnostic label and binding layout defaults.
     *
     * @throws IllegalArgumentException if the shader identifier is null
     */
    public ComputePipelineDescriptor {
        if (shader == null) throw new IllegalArgumentException("shader");
        label = label == null || label.isBlank() ? shader.toString() : label;
        resources = resources == null ? ShaderResourceLayout.EMPTY : resources;
    }
}
