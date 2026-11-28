/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.uniform.impl;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import combatant.client.render.engine.uniform.ShaderUniformBindings;

public enum ThemeShockwaveUniforms {
    ;
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("ThemeShockwave");
    private static final ShaderUniformBindings.Writer DATA = BLOCK.writer();

    /** Six slots of (texture-space origin x/y, radius in screen-height units, aspect); zero radius disables a slot. */
    public static GpuBufferSlice upload(float[] impulses) {
        DATA.vec4("u_Wave0", impulses[0], impulses[1], impulses[2], impulses[3])
                .vec4("u_Wave1", impulses[4], impulses[5], impulses[6], impulses[7])
                .vec4("u_Wave2", impulses[8], impulses[9], impulses[10], impulses[11])
                .vec4("u_Wave3", impulses[12], impulses[13], impulses[14], impulses[15])
                .vec4("u_Wave4", impulses[16], impulses[17], impulses[18], impulses[19])
                .vec4("u_Wave5", impulses[20], impulses[21], impulses[22], impulses[23]);
        return DATA.upload(2);
    }
}
