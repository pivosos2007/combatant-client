/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

public enum AdvancedBlendMode {
    OPAQUE,
    ALPHA,
    PREMULTIPLIED_ALPHA,
    ADDITIVE,
    /** Source-alpha weighted additive color and alpha (SRC_ALPHA, ONE). */
    ALPHA_ADDITIVE
}
