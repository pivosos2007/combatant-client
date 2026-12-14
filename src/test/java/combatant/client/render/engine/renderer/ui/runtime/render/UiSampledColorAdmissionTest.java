/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.rhi.resource.RhiSamplerSpec;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.UiShapeProjection;
import combatant.client.render.engine.ui.geometry.UiCornerSpec;
import combatant.client.render.engine.ui.geometry.UiEdgeSpec;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiCircle;
import combatant.client.render.engine.ui.geometry.impl.UiPolyline;
import combatant.client.render.engine.ui.material.UiTexturePlacement;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.OptionalDouble;

import static combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef.Sampling.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiSampledColorAdmissionTest {
    private static final int SAMPLED = GpuTexture.USAGE_TEXTURE_BINDING;

    @Test
    void acceptsValidSampled2dViewIncludingNonzeroBaseMip() {
        var texture = new TestTexture();
        assertTrue(UiAssetTextureAccess.acceptsColorView(new TestView(texture, 0, 4)));
        assertTrue(UiAssetTextureAccess.acceptsColorView(new TestView(texture, 2, 2)));
    }

    @Test
    void rejectsUnsupportedTextureShapeUsageFormatAndSamples() {
        var texture = new TestTexture();
        var view = new TestView(texture, 0, 1);
        texture.layers = 2;
        assertFalse(UiAssetTextureAccess.acceptsColorView(view));
        texture.layers = 1;
        texture.usage = SAMPLED | GpuTexture.USAGE_CUBEMAP_COMPATIBLE;
        assertFalse(UiAssetTextureAccess.acceptsColorView(view));
        texture.usage = GpuTexture.USAGE_RENDER_ATTACHMENT;
        assertFalse(UiAssetTextureAccess.acceptsColorView(view));
        texture.usage = SAMPLED;
        texture.format = GpuFormat.RGBA16_FLOAT;
        assertFalse(UiAssetTextureAccess.acceptsColorView(view));
        texture.format = GpuFormat.RGBA8_UNORM;
        texture.samples = 4;
        assertFalse(UiAssetTextureAccess.acceptsColorView(view));
        texture.samples = 1;
        assertTrue(UiAssetTextureAccess.acceptsColorView(view));
    }

    @Test
    void rejectsClosedViewsAndInvalidMipRangesBeforeReadingExtent() {
        var texture = new TestTexture();
        assertFalse(UiAssetTextureAccess.acceptsColorView(null));
        assertFalse(UiAssetTextureAccess.acceptsColorView(new TestView(null, 0, 1)));
        assertFalse(UiAssetTextureAccess.acceptsColorView(new TestView(texture, -1, 1)));
        assertFalse(UiAssetTextureAccess.acceptsColorView(new TestView(texture, 4, 1)));
        assertFalse(UiAssetTextureAccess.acceptsColorView(new TestView(texture, 0, 0)));
        assertFalse(UiAssetTextureAccess.acceptsColorView(new TestView(texture, 2, Integer.MAX_VALUE)));
        var view = new TestView(texture, 0, 1);
        view.closed = true;
        assertFalse(UiAssetTextureAccess.acceptsColorView(view));
        view.closed = false;
        texture.closed = true;
        assertFalse(UiAssetTextureAccess.acceptsColorView(view));
        texture.closed = false;
        texture.width = 0;
        assertFalse(UiAssetTextureAccess.acceptsColorView(view));
    }

    @Test
    void nativeSamplerMustBeLiveAndMatchExplicitPolicy() {
        var lease = new TestLease();
        lease.nativeSampling = RhiSamplerSpec.CLAMP_LINEAR;
        assertSame(lease.sampler, UiAssetTextureAccess.colorSampler(lease, DEFAULT));
        assertSame(lease.sampler, UiAssetTextureAccess.colorSampler(lease, LINEAR));
        assertNull(UiAssetTextureAccess.colorSampler(lease, NEAREST));
        lease.sampler.close();
        assertNull(UiAssetTextureAccess.colorSampler(lease, DEFAULT));
        assertNull(UiAssetTextureAccess.colorSampler(lease, LINEAR));
    }

    @Test
    void rejectedLegacyDefaultSamplerReleasesLeaseBeforeRecording() {
        var lease = new TestLease();
        lease.sampler.close();
        assertFalse(UiImageRendererBridge.submitAcquired(lease.reference(), lease,
                acquired -> UiAssetTextureAccess.colorSampler(acquired, DEFAULT) != null, () -> true,
                ignored -> fail("Invalid sampler retained"), ignored -> fail("Invalid sampler recorded")));
        assertEquals(1, lease.closes);
    }

    @Test
    void retainedGeometryUsesNativePlacementAndKeepsLegacyRouteWhenAbsent() {
        var reference = new TestLease().reference();
        var placement = new UiTexturePlacement(UiTexturePlacement.Fit.CONTAIN,
                UiTexturePlacement.Uv.FULL, .5f, .5f, DEFAULT);
        assertNull(UiImageRendererBridge.retainedPlacement(reference, null, null));
        assertSame(placement, UiImageRendererBridge.retainedPlacement(reference, placement, null));
        var coverage = UiShape.circle(50, 50, 40);
        assertSame(placement, UiImageRendererBridge.retainedPlacement(reference, placement, coverage));
        assertSame(UiTexturePlacement.DEFAULT, UiImageRendererBridge.retainedPlacement(reference, null, coverage));
        // Independent coverage does not change the placement reference box or intrinsic aspect.
        var resolved = placement.resolve(UiRect.of(0, 0, 100, 100), 200, 100);
        assertEquals(100f, resolved.bounds().width(), .001f);
        assertEquals(50f, resolved.bounds().height(), .001f);
        assertEquals(25f, resolved.bounds().y(), .001f);
    }

    @Test
    void retainedGeometryNeverInterpretsDetachedMapsAsNativeGeometry() {
        var reference = new TestLease().reference();
        assertThrows(IllegalArgumentException.class, () -> UiImageRendererBridge.retainedPlacement(
                reference, Map.of("fit", "cover"), null));
        assertThrows(IllegalArgumentException.class, () -> UiImageRendererBridge.retainedPlacement(
                reference, UiTexturePlacement.DEFAULT, Map.of("shape", "circle")));
    }

    @Test
    void typedGeometryRejectsUnversionedUnavailableAndUnsupportedAssets() {
        var unversioned = new UiAssetRef(UiAssetKind.TEXTURE, "test:legacy", 16, 16);
        var coverage = UiShape.rect(0, 0, 16, 16);
        assertNull(UiImageRendererBridge.retainedPlacement(unversioned, null, null));
        assertThrows(IllegalArgumentException.class, () -> UiImageRendererBridge.retainedPlacement(
                unversioned, null, coverage));
        for (var reference : new UiAssetRef[]{
                new UiAssetRef(UiAssetKind.TEXTURE, "test:pending", 16, 16,
                        UiAssetRef.Availability.PENDING, 1, 0, DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED),
                new UiAssetRef(UiAssetKind.SVG, "test:svg", 16, 16,
                        UiAssetRef.Availability.READY, 1, 1, DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED),
                new UiAssetRef(UiAssetKind.TEXTURE, "test:encoded", 16, 16,
                        UiAssetRef.Availability.READY, 1, 1, DEFAULT, UiAssetRef.ColorEncoding.SRGB)}) {
            assertThrows(IllegalArgumentException.class, () -> UiImageRendererBridge.retainedPlacement(
                    reference, UiTexturePlacement.DEFAULT, null));
        }
    }

    @Test
    void localCircleTracksCurrentImageOriginAndScaleWithoutRefitting() {
        var local = UiShape.circle(10, 12, 4);
        var first = (UiCircle) UiShapeProjection.closed(local, 100, 50, 2);
        var second = (UiCircle) UiShapeProjection.closed(local, 20, 10, .5f);
        assertEquals(120d, first.centerX());
        assertEquals(74d, first.centerY());
        assertEquals(8d, first.radius());
        assertEquals(25d, second.centerX());
        assertEquals(16d, second.centerY());
        assertEquals(2d, second.radius());
        assertEquals(4d, local.radius());
    }

    @Test
    void projectedBoxPreservesMixedCornersAndCenteredEdge() {
        var local = UiBoxShape.rect(2, 4, 100, 80).squircle(4)
                .topLeft(UiCornerSpec.rounded(3, 5)).bottomRight(UiCornerSpec.chamfered(6, 8))
                .top(UiEdgeSpec.notchedCenter(12, 4)).right(UiEdgeSpec.cut(20, 8, 3)).build();
        var mapped = (UiBoxShape) UiShapeProjection.closed(local, 10, 20, 2);
        assertEquals(UiRect.of(14, 28, 200, 160), mapped.bounds());
        assertEquals(local.form(), mapped.form());
        assertEquals(4f, mapped.squircleExponent());
        assertEquals(6f, mapped.topLeft().radiusX());
        assertEquals(10f, mapped.topLeft().radiusY());
        assertEquals(16f, mapped.bottomRight().cutY());
        assertEquals(-1f, mapped.top().offset());
        assertEquals(24f, mapped.top().size());
        assertEquals(40f, mapped.right().offset());
        assertEquals(6f, mapped.right().depth());
    }

    @Test
    void projectedContourPreservesOrderAndRejectsUnsupportedGeometry() {
        var local = UiShape.polyline(new double[]{0, 0, 20, 0, 10, 10}, 3, true);
        var mapped = (UiPolyline) UiShapeProjection.closed(local, 10, 20, 2);
        assertArrayEquals(new double[]{10, 20, 50, 20, 30, 40}, mapped.coordinates().copy());
        assertThrows(IllegalArgumentException.class, () -> UiShapeProjection.closed(
                UiShape.polyline(new double[]{0, 0, 20, 0, 10, 10}, 3, false), 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> UiShapeProjection.closed(
                UiShape.arc(10, 10, 8, 0, 180), 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> UiShapeProjection.closed(local, 0, 0, Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> UiShapeProjection.closed(local, Float.MAX_VALUE, 0, 1));
    }

    private static final class TestTexture implements GpuTexture, IMsaaTexture {
        int width = 32, layers = 1, usage = SAMPLED, samples = 1;
        GpuFormat format = GpuFormat.RGBA8_UNORM;
        boolean closed;
        @Override public int getWidth(int mip) { return width == 0 ? 0 : Math.max(1, width >> mip); }
        @Override public int getHeight(int mip) { return Math.max(1, 16 >> mip); }
        @Override public int getDepthOrLayers() { return layers; }
        @Override public int getMipLevels() { return 4; }
        @Override public GpuFormat getFormat() { return format; }
        @Override public int usage() { return usage; }
        @Override public String getLabel() { return "test"; }
        @Override public boolean isClosed() { return closed; }
        @Override public void close() { closed = true; }
        @Override public void combatant$setSamples(int value) { samples = value; }
        @Override public int combatant$getSamples() { return samples; }
        @Override public boolean combatant$isMsaa() { return samples > 1; }
        @Override public int combatant$getGlId() { return 0; }
    }

    private static final class TestView implements GpuTextureView {
        final TestTexture texture;
        final int base, levels;
        boolean closed;
        TestView(TestTexture texture, int base, int levels) {
            this.texture = texture;
            this.base = base;
            this.levels = levels;
        }
        @Override public GpuTexture texture() { return texture; }
        @Override public int baseMipLevel() { return base; }
        @Override public int mipLevels() { return levels; }
        private void checkMip(int mip) {
            if (base < 0 || base >= texture.getMipLevels() || levels <= 0
                    || levels > texture.getMipLevels() - base || mip < 0 || mip >= levels)
                fail("Invalid mip view accessed");
        }
        @Override public int getWidth(int mip) { checkMip(mip); return texture.getWidth(base + mip); }
        @Override public int getHeight(int mip) { checkMip(mip); return texture.getHeight(base + mip); }
        @Override public boolean isClosed() { return closed; }
        @Override public void close() { closed = true; }
    }

    private static final class TestSampler implements GpuSampler {
        boolean closed;
        @Override public AddressMode getAddressModeU() { return AddressMode.CLAMP_TO_EDGE; }
        @Override public AddressMode getAddressModeV() { return AddressMode.CLAMP_TO_EDGE; }
        @Override public FilterMode getMinFilter() { return FilterMode.LINEAR; }
        @Override public FilterMode getMagFilter() { return FilterMode.LINEAR; }
        @Override public int getMaxAnisotropy() { return 1; }
        @Override public OptionalDouble getMaxLod() { return OptionalDouble.empty(); }
        @Override public boolean isClosed() { return closed; }
        @Override public void close() { closed = true; }
    }

    private static final class TestLease implements UiAssetTextureAccess.Lease {
        private final TestSampler sampler = new TestSampler();
        private RhiSamplerSpec nativeSampling;
        private int closes;
        @Override public UiAssetRef reference() {
            return new UiAssetRef(UiAssetKind.TEXTURE, "test:color", 32, 16,
                    UiAssetRef.Availability.READY, 1, 1, DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED);
        }
        @Override public RenderResourceManager resources() { return null; }
        @Override public GpuTextureView view() { return null; }
        @Override public GpuSampler sampler() { return sampler; }
        @Override public RhiSamplerSpec nativeSampling() { return nativeSampling; }
        @Override public boolean isCurrent() { return true; }
        @Override public void close() { closes++; }
    }
}
