/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

/**
 * Shader stage identifiers used by native pipeline declarations and backend capability queries.
 * Presence in this enumeration does not imply support on the current device; callers must
 * consult the active backend's stage set before selecting an optional stage.
 * These identifiers are distinct from the execution scopes of {@link RhiResourceBarrier}.
 */
public enum RhiShaderStage {
    VERTEX,
    TESS_CONTROL,
    TESS_EVALUATION,
    GEOMETRY,
    FRAGMENT,
    COMPUTE
}
