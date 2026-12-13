/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import combatant.client.render.engine.pipeline.ExtendedRenderPipelineBuilder;
import combatant.client.render.engine.rhi.backend.gl.clip.GlStencilShapeClipBackend;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class RhiDrawSupportTest {
    @Test
    void runAllIsolatedExecutesRemainingStepsWhenEarlierStepsThrow() {
        List<String> ran = new ArrayList<>();
        List<String> failedLabels = new ArrayList<>();

        int failures = RhiDrawSupport.runAllIsolated(
                (label, error) -> failedLabels.add(label + ":" + error.getMessage()),
                RhiDrawSupport.step("first", () -> {
                    ran.add("first");
                    throw new IllegalStateException("boom-1");
                }),
                RhiDrawSupport.step("second", () -> ran.add("second")),
                null,
                RhiDrawSupport.step("third", () -> {
                    ran.add("third");
                    throw new AssertionError("boom-3");
                }),
                RhiDrawSupport.step("fourth", () -> ran.add("fourth"))
        );

        assertEquals(2, failures);
        assertEquals(List.of("first", "second", "third", "fourth"), ran);
        assertEquals(List.of("first:boom-1", "third:boom-3"), failedLabels);
    }

    @Test
    void unusedGlStencilShapeClipBackendCloseIsSafeAndIdempotentWithoutGlContext() {
        GlStencilShapeClipBackend backend = new GlStencilShapeClipBackend();
        assertFalse(backend.isActive());

        assertDoesNotThrow(() -> {
            backend.close();
            backend.close();
        });
        assertFalse(backend.isActive());
        assertEquals("none", backend.lastFailureReason());
    }

    @Test
    void pipelineUsesDynamicTransformsInspectsAndCachesUniformDeclaration() {
        IdentityHashMap<RenderPipeline, Boolean> cache = new IdentityHashMap<>();
        assertFalse(RhiDrawSupport.pipelineUsesDynamicTransforms(cache, null));
        assertFalse(RhiDrawSupport.pipelineUsesUniform(null, "DynamicTransforms"));

        RenderPipeline withDynamic = new ExtendedRenderPipelineBuilder()
                .withLocation(Identifier.fromNamespaceAndPath("combatant", "test/with_dynamic"))
                .withVertexFormat(DefaultVertexFormat.POSITION, PrimitiveTopology.TRIANGLES)
                .withVertexShader(Identifier.withDefaultNamespace("core/position"))
                .withFragmentShader(Identifier.withDefaultNamespace("core/position"))
                .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                .build();

        RenderPipeline withoutDynamic = new ExtendedRenderPipelineBuilder()
                .withLocation(Identifier.fromNamespaceAndPath("combatant", "test/without_dynamic"))
                .withVertexFormat(DefaultVertexFormat.POSITION, PrimitiveTopology.TRIANGLES)
                .withVertexShader(Identifier.withDefaultNamespace("core/position"))
                .withFragmentShader(Identifier.withDefaultNamespace("core/position"))
                .withUniform("MeshData", UniformType.UNIFORM_BUFFER)
                .build();

        assertTrue(RhiDrawSupport.pipelineUsesDynamicTransforms(cache, withDynamic));
        assertTrue(RhiDrawSupport.pipelineUsesDynamicTransforms(cache, withDynamic));
        assertFalse(RhiDrawSupport.pipelineUsesDynamicTransforms(cache, withoutDynamic));
        assertFalse(RhiDrawSupport.pipelineUsesDynamicTransforms(cache, withoutDynamic));
        assertEquals(Boolean.TRUE, cache.get(withDynamic));
        assertEquals(Boolean.FALSE, cache.get(withoutDynamic));
    }
}
