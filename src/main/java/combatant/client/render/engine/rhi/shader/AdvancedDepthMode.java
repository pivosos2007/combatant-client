/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Depth comparison and write policy for a native graphics draw. Enabled modes compare
 * incoming fragment depth against stored depth, including equality. They require a depth
 * attachment compatible with the pipeline; the caller must select a comparison consistent
 * with the projection and existing depth contents. The primary world depth uses reversed-Z.
 * This policy does not clear an attachment, change projection, or establish synchronization.
 */
public enum AdvancedDepthMode {
    /** Disables depth comparison and depth writes. */
    DISABLED,
    /** Tests incoming depth less than or equal to stored depth without updating it. */
    READ_ONLY_LEQUAL,
    /** Tests incoming depth less than or equal to stored depth and enables depth writes. */
    READ_WRITE_LEQUAL,
    /** Tests incoming depth greater than or equal to stored depth without updating it. */
    READ_ONLY_GREATER_EQUAL,
    /** Tests incoming depth greater than or equal to stored depth and enables depth writes. */
    READ_WRITE_GREATER_EQUAL;

    /**
     * @return whether the selected policy enables depth writes; fragments must still pass applicable tests
     */
    public boolean writesDepth() {
        return this == READ_WRITE_LEQUAL || this == READ_WRITE_GREATER_EQUAL;
    }

    /**
     * @return whether the selected comparison is greater-or-equal; false for disabled depth
     *         or less-or-equal comparison, irrespective of the actual projection or attachment
     */
    public boolean reversedZ() {
        return this == READ_ONLY_GREATER_EQUAL || this == READ_WRITE_GREATER_EQUAL;
    }
}
