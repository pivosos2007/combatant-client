/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef.Sampling;
import combatant.client.render.engine.rhi.resource.RhiSamplerSpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiNativeResidentSamplingTest {
    @Test void legacyFilterRequestCannotEraseIndependentNativeFilters() {
        var spec = new RhiSamplerSpec(RhiSamplerSpec.Address.REPEAT, RhiSamplerSpec.Address.MIRRORED_REPEAT,
                RhiSamplerSpec.Filter.NEAREST, RhiSamplerSpec.Filter.LINEAR, RhiSamplerSpec.Mipmaps.NEAREST_LEVEL);
        assertTrue(UiAssetTextureAccess.acceptsNativeSampling(Sampling.DEFAULT, spec));
        assertFalse(UiAssetTextureAccess.acceptsNativeSampling(Sampling.NEAREST, spec));
        assertFalse(UiAssetTextureAccess.acceptsNativeSampling(Sampling.LINEAR, spec));
        var linear = RhiSamplerSpec.uniform(RhiSamplerSpec.Address.REPEAT, RhiSamplerSpec.Filter.LINEAR);
        assertTrue(UiAssetTextureAccess.acceptsNativeSampling(Sampling.LINEAR, linear));
        assertFalse(UiAssetTextureAccess.acceptsNativeSampling(Sampling.NEAREST, linear));
    }
    @Test void comparisonSamplersCannotEnterColorImagePipeline() {
        var shadow = RhiSamplerSpec.CLAMP_LINEAR.withComparison(RhiSamplerSpec.Comparison.LESS);
        assertFalse(UiAssetTextureAccess.acceptsNativeSampling(Sampling.DEFAULT, shadow));
        assertFalse(UiAssetTextureAccess.acceptsNativeSampling(Sampling.LINEAR, shadow));
        var border = RhiSamplerSpec.uniform(RhiSamplerSpec.Address.CLAMP_TO_BORDER, RhiSamplerSpec.Filter.LINEAR);
        assertTrue(UiAssetTextureAccess.acceptsNativeSampling(Sampling.DEFAULT, border));
    }

    @Test void explicitLegacyInterpolationDoesNotAdmitReduction() {
        var max = RhiSamplerSpec.CLAMP_LINEAR.withReduction(RhiSamplerSpec.Reduction.MAX);
        assertTrue(UiAssetTextureAccess.acceptsNativeSampling(Sampling.DEFAULT, max));
        assertFalse(UiAssetTextureAccess.acceptsNativeSampling(Sampling.LINEAR, max));
        assertFalse(UiAssetTextureAccess.acceptsNativeSampling(Sampling.NEAREST, max));
    }

    @Test void legacyLinearMetadataDoesNotMasqueradeAsCubic() {
        var spec = RhiSamplerSpec.uniform(RhiSamplerSpec.Address.CLAMP_TO_EDGE, RhiSamplerSpec.Filter.CUBIC);
        assertTrue(UiAssetTextureAccess.acceptsNativeSampling(Sampling.DEFAULT, spec));
        assertFalse(UiAssetTextureAccess.acceptsNativeSampling(Sampling.NEAREST, spec));
        assertFalse(UiAssetTextureAccess.acceptsNativeSampling(Sampling.LINEAR, spec));
    }
}
