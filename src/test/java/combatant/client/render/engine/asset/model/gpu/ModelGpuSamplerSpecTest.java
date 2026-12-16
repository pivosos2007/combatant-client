/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.asset.model.gpu;

import combatant.client.render.engine.asset.model.data.ModelTexture;
import combatant.client.render.engine.rhi.resource.RhiSamplerSpec;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static combatant.client.render.engine.rhi.resource.RhiSamplerSpec.Address.*;
import static combatant.client.render.engine.rhi.resource.RhiSamplerSpec.Filter.*;
import static combatant.client.render.engine.rhi.resource.RhiSamplerSpec.Mipmaps.*;
import static org.junit.jupiter.api.Assertions.*;

final class ModelGpuSamplerSpecTest {
    @Test
    void gltfMinificationModesPreserveBothFilteringAxes() {
        int[] values = {9728, 9729, 9984, 9985, 9986, 9987};
        RhiSamplerSpec.Filter[] filters = {NEAREST, LINEAR, NEAREST, LINEAR, NEAREST, LINEAR};
        RhiSamplerSpec.Mipmaps[] mips = {DISABLED, DISABLED, NEAREST_LEVEL, NEAREST_LEVEL, LINEAR_LEVELS, LINEAR_LEVELS};
        for (int i = 0; i < values.length; i++) {
            var source = new ModelTexture("", "image/png", ByteBuffer.wrap(new byte[]{1}), 9728, values[i], 33648, 10497);
            var spec = ModelGpuTextureCompiler.samplerSpec(source);
            assertEquals(filters[i], spec.minification());
            assertEquals(NEAREST, spec.magnification());
            assertEquals(mips[i], spec.mipmaps());
            assertEquals(MIRRORED_REPEAT, spec.u());
            assertEquals(REPEAT, spec.v());
        }
    }
}
