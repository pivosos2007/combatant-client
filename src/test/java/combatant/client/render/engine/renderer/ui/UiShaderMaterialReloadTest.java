/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.ReadOnlyTableLimits;
import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import combatant.client.render.engine.ui.material.UiTintBandMaterial;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import combatant.client.render.engine.rhi.resource.FrameResourceRetirementQueue;
import combatant.client.render.engine.rhi.resource.NativeMeshPipelineCache;
import combatant.client.render.engine.rhi.shader.MeshPipelineDescriptor;
import combatant.client.render.engine.rhi.shader.RhiMeshPipeline;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class UiShaderMaterialReloadTest {
    private static UiMaterialContract.Definition<UiShaderMaterialSpec> definition() {
        return UiTintBandMaterial.DEFINITION;
    }

    private static AdvancedShaderBackend backend() {
        return (AdvancedShaderBackend) Proxy.newProxyInstance(AdvancedShaderBackend.class.getClassLoader(),
                new Class<?>[]{AdvancedShaderBackend.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "readOnlyTableLimits" -> new ReadOnlyTableLimits(65536L, 16, 1024);
                    case "supportsFragmentStorageTables", "supportsFragmentSampledTextures" -> true;
                    default -> throw new AssertionError(method);
                });
    }

    @Test void enumeratesNativeMaterialPermutationsWithoutAcquiringAnyResource() {
        var material = definition().defaults();
        var all = UiNativeTablePaint.materialDescriptors(backend(), true, material);
        assertEquals(54, all.size());
        assertEquals(54, new HashSet<>(all).size());
        var sampled = UiNativeTablePaint.materialDescriptors(backend(), false, material);
        assertEquals(8, sampled.size());
        assertTrue(all.containsAll(sampled));
        assertTrue(sampled.stream().allMatch(d -> d.resources().count(ShaderResourceKind.STORAGE_BUFFER) == 0));
    }

    @Test void preparesMenuAndModulesWithTheSameDescriptorsUsedByDrawAdmission() {
        var material = definition().defaults();
        for (boolean storage : new boolean[]{true, false}) {
            var backend = backend();
            var clips = UiNativeClip.initialPipelines(backend, storage);
            assertEquals(4, clips.size());
            assertTrue(clips.contains(UiNativeClip.RectPrimitive.PIPELINE));
            for (var family : List.of(UiNativeClip.Family.SHAPE, UiNativeClip.Family.MSDF_TEXT,
                    UiNativeClip.Family.MASK_TEXT)) {
                assertTrue(clips.contains(storage ? family.storage : family.sampled));
            }
            var variants = UiNativeTablePaint.materialDescriptors(backend, storage, material);
            assertEquals(UiNativeTablePaint.descriptor(0, storage, 0, material),
                    UiShaderMaterialReload.initialMaterial(variants, material));
        }
    }

    @Test void warmedMenuAndModulesDescriptorsServeReloadAndRepeatedDrawWithoutRecompilation() throws Exception {
        var material = definition().defaults();
        var attempts = new AtomicInteger();
        var backend = (AdvancedShaderBackend) Proxy.newProxyInstance(
                AdvancedShaderBackend.class.getClassLoader(), new Class<?>[]{AdvancedShaderBackend.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "readOnlyTableLimits" -> new ReadOnlyTableLimits(65536L, 16, 1024);
                    case "supportsFragmentStorageTables", "supportsFragmentSampledTextures" -> true;
                    case "createMeshPipeline" -> {
                        attempts.incrementAndGet();
                        MeshPipelineDescriptor descriptor = (MeshPipelineDescriptor) args[0];
                        yield new RhiMeshPipeline() {
                            @Override public String label() { return descriptor.label(); }
                            @Override public int controlPoints() { return 0; }
                            @Override public void close() { }
                        };
                    }
                    default -> throw new AssertionError(method);
                });
        var cache = new NativeMeshPipelineCache();
        var queue = new FrameResourceRetirementQueue();
        var replace = NativeMeshPipelineCache.class.getDeclaredMethod("replaceGeneration",
                AdvancedShaderBackend.class, java.util.Collection.class, FrameResourceRetirementQueue.class);
        replace.setAccessible(true);
        List<MeshPipelineDescriptor> candidates = new ArrayList<>(UiNativeClip.initialPipelines(backend, true));
        var variants = UiNativeTablePaint.materialDescriptors(backend, true, material);
        var materialDescriptor = UiShaderMaterialReload.initialMaterial(variants, material);
        candidates.add(materialDescriptor);
        replace.invoke(cache, backend, candidates, queue);
        assertEquals(candidates.size(), attempts.get());
        // Actual menu/Modules requests use the exact warmed descriptors.
        List<MeshPipelineDescriptor> actualRequests = List.of(
                UiNativeClip.RectPrimitive.PIPELINE,
                UiNativeClip.Family.SHAPE.storage,
                UiNativeClip.Family.MSDF_TEXT.storage,
                UiNativeClip.Family.MASK_TEXT.storage,
                materialDescriptor);
        for (var descriptor : actualRequests) {
            assertNotNull(cache.acquire(backend, descriptor), descriptor.label());
            // A repeated backdrop/reopened menu reuses the same descriptor and handle.
            assertSame(cache.acquire(backend, descriptor), cache.acquire(backend, descriptor));
        }
        assertEquals(candidates.size(), attempts.get(), "Warmed descriptors must not call createMeshPipeline");
        // Reload publishes a new generation for the same request set.
        replace.invoke(cache, backend, candidates, queue);
        assertEquals(candidates.size() * 2, attempts.get());
        assertNotNull(cache.acquire(backend, UiNativeClip.Family.SHAPE.storage));
        assertNotNull(cache.acquire(backend, materialDescriptor));
        assertEquals(candidates.size() * 2, attempts.get());
        assertEquals(candidates.size(), queue.backlog());
        queue.drainAll();
    }

    @Test void validatesRegisteredSourceAndIncludeGraphWithoutCreatingPipelines() {
        var resources = (ResourceManager) Proxy.newProxyInstance(ResourceManager.class.getClassLoader(),
                new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("getResource")) throw new AssertionError(method);
                    var id = (Identifier) args[0];
                    var path = Path.of("src/main/resources/assets", id.getNamespace(), id.getPath());
                    return Files.isRegularFile(path) ? Optional.of(new Resource(null, () -> Files.newInputStream(path)))
                            : Optional.empty();
                });
        assertDoesNotThrow(() -> UiShaderMaterialReload.validateSources(resources, List.of(definition())));
    }

    @Test void missingMaterialResourceRejectsGenerationBeforeBackendCompilation() {
        var resources = (ResourceManager) Proxy.newProxyInstance(ResourceManager.class.getClassLoader(),
                new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("getResource")) throw new AssertionError(method);
                    return Optional.empty();
                });
        var failure = assertThrows(IllegalStateException.class,
                () -> UiShaderMaterialReload.validateSources(resources, List.of(definition())));
        assertTrue(failure.getMessage().contains("combatant:material/shader/tint-band"));
        assertNotNull(failure.getCause());
    }
}
