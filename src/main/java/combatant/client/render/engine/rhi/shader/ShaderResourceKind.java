/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/** Resource classes exposed by Combatant-native shader stages. */
public enum ShaderResourceKind {
    STORAGE_BUFFER,
    UNIFORM_BUFFER,
    SAMPLED_TEXTURE,
    SAMPLED_VOLUME,
    STORAGE_IMAGE,
    STORAGE_VOLUME
}
