/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef.Sampling;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.rhi.resource.RhiSamplerSpec;
import org.junit.jupiter.api.Test;

import static combatant.client.render.engine.ui.material.UiTexturePlacement.Fit.*;
import static org.junit.jupiter.api.Assertions.*;

class UiTexturePlacementTest {
    private static final UiRect BOX = UiRect.of(10, 20, 100, 100);
    private static final UiTexturePlacement.Uv FULL = UiTexturePlacement.Uv.FULL;

    @Test void stretchRetainsBoundsAndAuthoredOrientation() {
        var uv = new UiTexturePlacement.Uv(.75, .25, .25, .75);
        var result = placement(STRETCH, uv, 1, 0).resolve(BOX, 400, 200);
        assertSame(BOX, result.bounds());
        assertSame(uv, result.uv());
    }

    @Test void containPositionsWideAndTallImagesInDestinationSpace() {
        assertEquals(UiRect.of(10, 45, 100, 50),
                placement(CONTAIN, FULL, .5f, .5f).resolve(BOX, 400, 200).bounds());
        assertEquals(UiRect.of(10, 70, 100, 50),
                placement(CONTAIN, FULL, 0, 1).resolve(BOX, 400, 200).bounds());
        assertEquals(UiRect.of(60, 20, 50, 100),
                placement(CONTAIN, FULL, 1, 0).resolve(BOX, 200, 400).bounds());
    }

    @Test void coverCropsSourceWithoutChangingDestinationGeometry() {
        var wide = placement(COVER, FULL, .5f, .5f).resolve(BOX, 400, 200);
        assertSame(BOX, wide.bounds());
        assertEquals(new UiTexturePlacement.Uv(.25, 0, .75, 1), wide.uv());
        assertEquals(new UiTexturePlacement.Uv(.5, 0, 1, 1),
                placement(COVER, FULL, 1, 0).resolve(BOX, 400, 200).uv());
        assertEquals(new UiTexturePlacement.Uv(0, 0, 1, .5),
                placement(COVER, FULL, 1, 0).resolve(BOX, 200, 400).uv());
    }

    @Test void croppedRegionControlsAspectAndPositionInMirroredOrientation() {
        var uv = new UiTexturePlacement.Uv(.75, 0, .25, 1);
        var result = placement(COVER, uv, 0, .5f).resolve(BOX, 800, 200);
        assertEquals(new UiTexturePlacement.Uv(.75, 0, .5, 1), result.uv());
        var fitted = placement(CONTAIN, uv, .5f, .5f).resolve(BOX, 400, 200);
        assertSame(BOX, fitted.bounds());
        assertSame(uv, fitted.uv());
    }

    @Test void providerSamplingCannotBeOverridden() {
        var linear = new UiTexturePlacement(STRETCH, FULL, 0, 0, Sampling.LINEAR);
        assertEquals(Sampling.LINEAR, linear.effectiveSampling(Sampling.DEFAULT));
        assertEquals(Sampling.LINEAR, linear.effectiveSampling(Sampling.LINEAR));
        assertNull(linear.effectiveSampling(Sampling.NEAREST));
        assertEquals(Sampling.NEAREST, UiTexturePlacement.DEFAULT.effectiveSampling(Sampling.NEAREST));
        assertEquals(Sampling.DEFAULT, UiTexturePlacement.DEFAULT.effectiveSampling(Sampling.DEFAULT));
    }

    @Test void invalidOrUnrepresentableInputIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> placement(COVER, FULL, Float.NaN, 0));
        assertThrows(IllegalArgumentException.class, () -> placement(CONTAIN, FULL, -.1f, 0));
        assertThrows(IllegalArgumentException.class, () -> new UiTexturePlacement.Uv(0, 0, 2, 1));
        assertThrows(IllegalArgumentException.class, () -> new UiTexturePlacement.Uv(.5, 0, .5, 1));
        assertThrows(IllegalArgumentException.class, () -> new UiTexturePlacement.Uv(.5, 0, Math.nextUp(.5), 1));
        assertThrows(IllegalArgumentException.class, () -> UiTexturePlacement.DEFAULT.resolve(BOX, 0, 10));
        assertThrows(IllegalArgumentException.class, () -> UiTexturePlacement.DEFAULT.resolve(UiRect.of(0, 0, 0, 1), 10, 10));
        assertThrows(IllegalArgumentException.class, () -> UiTexturePlacement.DEFAULT.resolve(UiRect.of(Float.MAX_VALUE, 0, 1, 1), 10, 10));
    }

    @Test void nativeTilesKeepLogicalOriginAndIndependentAddressAxes() {
        var nativeSampler = new RhiSamplerSpec(RhiSamplerSpec.Address.REPEAT,
                RhiSamplerSpec.Address.MIRRORED_REPEAT, RhiSamplerSpec.Filter.NEAREST,
                RhiSamplerSpec.Filter.LINEAR, RhiSamplerSpec.Mipmaps.DISABLED);
        var tiled = UiTexturePlacement.tiled(new UiTexturePlacement.Tile(10, 20, 2.5f, 20));
        var result = tiled.resolve(BOX, 64, 32, 2, nativeSampler);
        assertSame(BOX, result.bounds());
        assertEquals(.75, result.uv().u0(), 1e-8);
        assertEquals(5.75, result.uv().u1(), 1e-8);
        assertEquals(1, result.uv().v0(), 1e-8);
        assertEquals(3.5, result.uv().v1(), 1e-8);
    }

    @Test void clampAxisDoesNotWrapAndTileRequiresNativeResidency() {
        var nativeSampler = new RhiSamplerSpec(RhiSamplerSpec.Address.REPEAT,
                RhiSamplerSpec.Address.CLAMP_TO_EDGE, RhiSamplerSpec.Filter.LINEAR,
                RhiSamplerSpec.Filter.LINEAR, RhiSamplerSpec.Mipmaps.DISABLED);
        var tiled = UiTexturePlacement.tiled(new UiTexturePlacement.Tile(25, 50, 0, 100));
        var result = tiled.resolve(BOX, 16, 16, 1, nativeSampler);
        assertEquals(-2, result.uv().v0(), 1e-8);
        assertEquals(0, result.uv().v1(), 1e-8);
        assertThrows(IllegalArgumentException.class, () -> tiled.resolve(BOX, 16, 16));
        assertThrows(IllegalArgumentException.class, () -> tiled.resolve(BOX, 16, 16, 1, null));
        assertThrows(IllegalArgumentException.class, () -> tiled.resolve(BOX, 16, 16, 1, RhiSamplerSpec.CLAMP_LINEAR));
    }

    @Test void borderCoordinatesDoNotWrapOutsideTheResidentImage() {
        var sampler = RhiSamplerSpec.uniform(RhiSamplerSpec.Address.CLAMP_TO_BORDER, RhiSamplerSpec.Filter.LINEAR);
        var tiled = UiTexturePlacement.tiled(new UiTexturePlacement.Tile(25, 50, 100, -100));
        var result = tiled.resolve(BOX, 16, 16, 1, sampler);
        assertEquals(-4, result.uv().u0(), 1e-8);
        assertEquals(0, result.uv().u1(), 1e-8);
        assertEquals(2, result.uv().v0(), 1e-8);
        assertEquals(4, result.uv().v1(), 1e-8);
    }

    @Test void mirroredOriginReductionAndFloatPhaseLimit() {
        var nativeSampler = RhiSamplerSpec.uniform(RhiSamplerSpec.Address.MIRRORED_REPEAT,
                RhiSamplerSpec.Filter.LINEAR);
        var tiled = UiTexturePlacement.tiled(new UiTexturePlacement.Tile(3, 3, 7, -7));
        var result = tiled.resolve(BOX, 16, 16, 1, nativeSampler);
        assertEquals(5.0 / 3.0, result.uv().u0(), 1e-8);
        assertEquals(1.0 / 3.0, result.uv().v0(), 1e-8);
        var tiny = UiTexturePlacement.tiled(new UiTexturePlacement.Tile(Float.MIN_NORMAL, 3, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> tiny.resolve(BOX, 16, 16, 1, nativeSampler));
    }

    private static UiTexturePlacement placement(UiTexturePlacement.Fit fit, UiTexturePlacement.Uv source,
                                                 float x, float y) {
        return new UiTexturePlacement(fit, source, x, y, Sampling.DEFAULT);
    }

    @Test void mirrorClampOriginIsNotReducedModuloRepeatPeriod() {
        var sampler = RhiSamplerSpec.uniform(RhiSamplerSpec.Address.MIRROR_CLAMP_TO_EDGE, RhiSamplerSpec.Filter.LINEAR);
        var tiled = UiTexturePlacement.tiled(new UiTexturePlacement.Tile(25, 50, 100, -100));
        var uv = tiled.resolve(BOX, 16, 16, 1, sampler).uv();
        assertEquals(-4, uv.u0(), 1e-8);
        assertEquals(0, uv.u1(), 1e-8);
        assertEquals(2, uv.v0(), 1e-8);
        assertEquals(4, uv.v1(), 1e-8);
    }
}
