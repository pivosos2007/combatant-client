/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.RhiSamplerBinding;
import combatant.client.render.engine.rhi.RhiUniformBinding;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class Renderer3DBatchBindingsTest {
    private static final Identifier TEX_A = Identifier.fromNamespaceAndPath("combatant", "a");
    private static final Identifier TEX_B = Identifier.fromNamespaceAndPath("combatant", "b");

    @Test
    void appendingBindingsKeepsEarlierSnapshotsAndCompatibilityRules() {
        GpuTextureView view = view();
        GpuSampler sampler = sampler();
        GpuSampler otherSampler = sampler();
        GpuBufferSlice sliceA = new GpuBufferSlice(null, 0L, 8L);
        GpuBufferSlice sliceB = new GpuBufferSlice(null, 0L, 16L);
        Renderer3D.BatchBindings none = Renderer3D.BatchBindings.none();

        assertSame(none, none.withSampler("u_Texture", (Identifier) null));
        assertSame(none, none.withSampler("u_Texture", (GpuTextureView) null, sampler));
        assertSame(none, none.withSampler("u_Texture", view, null));
        assertSame(none, none.withUniform(null, sliceA));
        assertSame(none, none.withUniform("Lighting", (GpuBufferSlice) null));
        assertFalse(none == none.withUniform("Lighting", sliceA));
        assertSame(none, none.withUniform("Lighting", null, () -> sliceA));
        assertSame(none, none.withUniform("Lighting", "merge", null));
        assertSame(none, none.withUniform(null, "merge", () -> sliceA));
        assertTrue(none.compatibleWith(Renderer3D.BatchBindings.none()));
        assertFalse(none.compatibleWith(null));

        var defaultNamed = none.withSampler(null, TEX_A);
        var explicitNamed = none.withSampler("u_Texture", TEX_A);
        assertTrue(defaultNamed.compatibleWith(explicitNamed));
        assertFalse(defaultNamed.compatibleWith(none.withSampler("u_Texture", TEX_B)));

        var viewBinding = none.withSampler("u_Texture", view, sampler);
        assertTrue(viewBinding.compatibleWith(none.withSampler("u_Texture", view, sampler)));
        assertFalse(viewBinding.compatibleWith(none.withSampler("other", view, sampler)));
        assertFalse(viewBinding.compatibleWith(none.withSampler("u_Texture", view, otherSampler)));
        assertFalse(defaultNamed.compatibleWith(viewBinding));

        var snapshot = defaultNamed;
        var extended = defaultNamed.withSampler("u_Lightmap", TEX_B);
        assertTrue(snapshot.compatibleWith(explicitNamed));
        assertFalse(snapshot.compatibleWith(extended));
        assertTrue(extended.compatibleWith(none.withSampler("u_Texture", TEX_A).withSampler("u_Lightmap", TEX_B)));
        assertFalse(extended.compatibleWith(none.withSampler("u_Lightmap", TEX_B).withSampler("u_Texture", TEX_A)));

        var direct = none.withUniform("Direct", sliceA);
        assertTrue(direct.compatibleWith(none.withUniform("Direct", sliceA)));
        assertFalse(direct.compatibleWith(none.withUniform("Direct", sliceB)));
        assertFalse(direct.compatibleWith(none.withUniform("Other", sliceA)));
        var deferred = none.withUniform("Deferred", "merge", () -> sliceA);
        assertTrue(deferred.compatibleWith(none.withUniform("Deferred", new String("merge"), () -> sliceB)));
        assertFalse(deferred.compatibleWith(none.withUniform("Deferred", "other", () -> sliceA)));

        var mixedA = none.withUniform("Direct", sliceA).withSampler("u_Texture", TEX_A);
        var mixedB = none.withSampler("u_Texture", TEX_A).withUniform("Direct", sliceA);
        assertTrue(mixedA.compatibleWith(mixedB));
        assertFalse(mixedA.compatibleWith(none.withSampler("u_Texture", TEX_A)));
        assertTrue(mixedA.compatibleWith(defaultNamed.withUniform("Direct", sliceA)));
    }

    @Test
    void applyToEmitsBindingsInOrderAndResolvesDeferredUniformsLazily() throws Exception {
        GpuTextureView view = view();
        GpuSampler sampler = sampler();
        GpuBufferSlice directSlice = new GpuBufferSlice(null, 0L, 8L);
        GpuBufferSlice deferredSlice = new GpuBufferSlice(null, 8L, 16L);
        AtomicInteger resolutions = new AtomicInteger();
        var bindings = Renderer3D.BatchBindings.none()
                .withSampler("u_Texture", view, sampler)
                .withUniform("Direct", directSlice)
                .withUniform("Deferred", "merge", () -> {
                    resolutions.incrementAndGet();
                    return deferredSlice;
                });
        assertEquals(0, resolutions.get());

        RhiDrawCommand.Builder builder = RhiDrawCommand.builder("test");
        bindings.applyTo(builder, null);
        assertEquals(1, resolutions.get());
        assertEquals(List.of(
                new RhiUniformBinding("Direct", directSlice),
                new RhiUniformBinding("Deferred", deferredSlice)), builderField(builder, "uniforms"));
        assertEquals(List.of(new RhiSamplerBinding("u_Texture", view, sampler)),
                builderField(builder, "samplers"));

        bindings.applyTo(RhiDrawCommand.builder("second"), null);
        assertEquals(2, resolutions.get());
    }

    @SuppressWarnings("unchecked")
    private static <T> T builderField(RhiDrawCommand.Builder builder, String name) throws Exception {
        Field field = RhiDrawCommand.Builder.class.getDeclaredField(name);
        field.setAccessible(true);
        return (T) field.get(builder);
    }

    private static GpuTextureView view() {
        return (GpuTextureView) Proxy.newProxyInstance(
                GpuTextureView.class.getClassLoader(),
                new Class<?>[]{GpuTextureView.class},
                (proxy, method, args) -> defaultValue(method.getReturnType()));
    }

    private static GpuSampler sampler() {
        return (GpuSampler) Proxy.newProxyInstance(
                GpuSampler.class.getClassLoader(),
                new Class<?>[]{GpuSampler.class},
                (proxy, method, args) -> defaultValue(method.getReturnType()));
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0.0;
        if (type == float.class) return 0.0f;
        return null;
    }
}
