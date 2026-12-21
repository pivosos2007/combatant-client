/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Resource categories used by native shader declarations and backend binding validation.
 * A category identifies the binding interface, not the resource's allocation policy or availability.
 */
public enum ShaderResourceKind {
    /** Shader storage buffer. */
    STORAGE_BUFFER,
    /** Read-only uniform buffer. */
    UNIFORM_BUFFER,
    /** Sampled texture binding. */
    SAMPLED_TEXTURE,
    /** Sampled three-dimensional volume binding. */
    SAMPLED_VOLUME,
    /** Storage image binding. */
    STORAGE_IMAGE,
    /** Storage three-dimensional volume binding. */
    STORAGE_VOLUME
}
