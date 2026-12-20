/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRetainedMaterial;
import combatant.client.render.engine.renderer.ui.runtime.render.UiScopedAssetTextureAccess;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.rhi.shader.SampledTextureBinding;
import combatant.client.render.engine.shader.UiShaderMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialTextureInput;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.runtime.OwnerScope;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

import static org.junit.jupiter.api.Assertions.*;

final class UiMaterialResourceOwnershipTest {
    private static final Map<String, Object> REQUEST = Map.of(
            "assetType", "test", "asset", "test:icon");
    private static final Identifier MATERIAL_ID = Identifier.fromNamespaceAndPath("test", "retained_owner");
    private static final Identifier SHADER_ID = Identifier.fromNamespaceAndPath(
            "combatant", "shaders/ui/materials/custom/texture_tint.glsl");

    @Test
    void retainedMaterialRegistrationDisappearingAfterAcquireRefusesTransferAndPublication() throws Exception {
        var registry = new UiAssetRegistry();
        var provider = new TestProvider();
        var replacement = new TestProvider();
        try (var resources = new RenderResourceManager();
             var owner = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true);
             var nextOwner = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var registration = registry.registerScoped("test", UiAssetKind.TEXTURE, owner, provider);
            var retained = retained(registry);
            var access = new UiScopedAssetTextureAccess(registry);
            var bound = resolve(retained, registry, access);
            assertNotNull(bound);
            assertTrue(bound.texturesBound());
            assertEquals(registration.generation(), bound.textures().getFirst().expected().generation());

            var color = new TestView(new TestTexture(GpuFormat.RGBA8_UNORM, 320, 180), 0, 1);
            var replay = new TestView(new TestTexture(GpuFormat.RGBA8_UNORM, 320, 180), 0, 1);
            var rhi = backend(resources);
            var published = new ArrayList<SampledTextureBinding>();
            UiNativeTablePaint.appendTexturedMaterial(rhi, bound, color, replay, () -> true, () -> {
                // Registration disappears after native acquisition and before command publication.
                registration.close();
                registry.registerScoped("test", UiAssetKind.TEXTURE, nextOwner, replacement);
            }, bindings -> {
                published.addAll(bindings);
                return true;
            });
            var lease = provider.lastLease;
            assertNotNull(lease);
            assertTrue(published.isEmpty(), "revoked material must never reach command publication");
            assertEquals(1, provider.acquired);
            assertEquals(1, lease.closes, "untransferred pins are discarded exactly once");
            assertEquals(0, replacement.resolved, "no foreign replacement metadata is consulted");
            assertEquals(0, replacement.acquired, "no foreign replacement resource is acquired");
            assertFalse(resources.hasPendingFrameResources(), "refused transfer must not retire pins");

            UiNativeTablePaint.appendTexturedMaterial(rhi, bound, color, replay, () -> true, bindings -> {
                published.addAll(bindings);
                return true;
            });
            assertTrue(published.isEmpty());
            assertEquals(0, replacement.resolved);
            assertEquals(0, replacement.acquired);
            assertEquals(1, lease.closes);
            assertFalse(resources.hasPendingFrameResources());
        }
    }

    @Test
    void retainedMaterialPublishesThroughNativeAcquireTransferAndFrameOwnership() throws Exception {
        var registry = new UiAssetRegistry();
        var provider = new TestProvider();
        TestLease lease;
        List<SampledTextureBinding> published = new ArrayList<>();
        try (var resources = new RenderResourceManager();
             var owner = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            registry.registerScoped("test", UiAssetKind.TEXTURE, owner, provider);
            var retained = retained(registry);
            var bound = resolve(retained, registry, new UiScopedAssetTextureAccess(registry));
            assertNotNull(bound);
            assertTrue(bound.texturesBound());
            var color = new TestView(new TestTexture(GpuFormat.RGBA8_UNORM, 320, 180), 0, 1);
            var replay = new TestView(new TestTexture(GpuFormat.RGBA8_UNORM, 320, 180), 0, 1);
            var rhi = backend(resources);
            UiNativeTablePaint.appendTexturedMaterial(rhi, bound, color, replay, () -> true, bindings -> {
                published.addAll(bindings);
                return true;
            });
            lease = provider.lastLease;
            assertNotNull(lease);
            assertEquals(1, published.size());
            assertEquals(UiShaderMaterialContract.textureBinding(0), published.getFirst().binding());
            assertSame(lease.view, published.getFirst().texture());
            assertSame(lease.sampler, published.getFirst().sampler());
            assertEquals(0, lease.closes, "transferred pin outlives publication until fence retirement");
            assertTrue(resources.hasPendingFrameResources());
        }
        assertEquals(1, lease.closes, "frame retirement releases the published pin exactly once");
    }

    private static UiRetainedMaterial<UiShaderMaterialSpec> retained(UiAssetRegistry registry) {
        var input = UiMaterialTextureInput.deferred(REQUEST);
        var definition = UiShaderMaterialSpec.definition(MATERIAL_ID, SHADER_ID, List.of(),
                List.of(new UiShaderMaterialSpec.Texture("image", input)));
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, inputs -> true);
        var grants = UiRetainedMaterial.ResourceGrants.capture(registry, admission);
        var instance = admission.instantiate(Map.of());
        return new UiRetainedMaterial<>(registry, admission, instance, grants);
    }

    private static UiShaderMaterialSpec resolve(UiRetainedMaterial<?> retained, UiAssetRegistry registry,
                                                UiAssetTextureAccess access) throws Exception {
        var method = UiRetainedMaterial.class.getDeclaredMethod("resolve", UiAssetRegistry.class,
                UiAssetTextureAccess.class);
        method.setAccessible(true);
        return (UiShaderMaterialSpec) method.invoke(retained, registry, access);
    }

    private static CombatantRhi backend(RenderResourceManager resources) {
        return (CombatantRhi) Proxy.newProxyInstance(CombatantRhi.class.getClassLoader(),
                new Class<?>[]{CombatantRhi.class}, (proxy, method, args) -> {
                    if (method.getName().equals("resources")) return resources;
                    throw new AssertionError("Unexpected backend call: " + method.getName());
                });
    }

    private static final class TestProvider implements UiScopedAssetTextureAccess.Provider {
        int resolved;
        int acquired;
        TestLease lastLease;

        @Override public UiAssetRef resolve(UiProps props, String type, String id, float width, float height) {
            resolved++;
            assertEquals("test:icon", id);
            return new UiAssetRef(UiAssetKind.TEXTURE, "test:icon", 32, 32, UiAssetRef.Availability.READY,
                    0, 2, UiAssetRef.Sampling.DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED);
        }

        @Override public UiAssetTextureAccess.Lease acquire(UiProps request, UiAssetRef expected,
                                                             RenderResourceManager resources) {
            acquired++;
            var texture = new TestTexture(GpuFormat.RGBA8_UNORM, 32, 32);
            lastLease = new TestLease(expected, resources, texture);
            return lastLease;
        }
    }

    private static final class TestLease implements UiAssetTextureAccess.Lease {
        final UiAssetRef reference;
        final RenderResourceManager resources;
        final TestTexture texture;
        final TestView view;
        final TestSampler sampler = new TestSampler();
        boolean current = true;
        int closes;

        TestLease(UiAssetRef reference, RenderResourceManager resources, TestTexture texture) {
            this.reference = reference;
            this.resources = resources;
            this.texture = texture;
            this.view = new TestView(texture, 0, 1);
        }

        @Override public UiAssetRef reference() { return reference; }
        @Override public RenderResourceManager resources() { return resources; }
        @Override public GpuTextureView view() { return view; }
        @Override public GpuSampler sampler() { return sampler; }
        @Override public boolean isCurrent() { return current && closes == 0; }
        @Override public void close() { closes++; }
    }

    private static final class TestTexture implements GpuTexture {
        final GpuFormat format;
        final int width, height;
        boolean closed;

        TestTexture(GpuFormat format, int width, int height) {
            this.format = format;
            this.width = width;
            this.height = height;
        }

        @Override public int getWidth(int mip) { return Math.max(1, width >> mip); }
        @Override public int getHeight(int mip) { return Math.max(1, height >> mip); }
        @Override public int getDepthOrLayers() { return 1; }
        @Override public int getMipLevels() { return 4; }
        @Override public GpuFormat getFormat() { return format; }
        @Override public int usage() { return USAGE_TEXTURE_BINDING; }
        @Override public String getLabel() { return "test"; }
        @Override public boolean isClosed() { return closed; }
        @Override public void close() { closed = true; }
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
        @Override public int getWidth(int mip) { return texture.getWidth(base + mip); }
        @Override public int getHeight(int mip) { return texture.getHeight(base + mip); }
        @Override public boolean isClosed() { return closed || texture.closed; }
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
}
