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
import combatant.client.render.engine.ui.material.UiMaterialCatalog;
import combatant.client.render.engine.ui.material.UiMaterialRegistry;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

final class UiShaderMaterialReloadTest {
    private static UiMaterialRegistry.Definition<UiShaderMaterialSpec> definition() {
        return UiMaterialCatalog.registry().find(Identifier.fromNamespaceAndPath("combatant", "material/shader/tint-band"),
                UiShaderMaterialSpec.class);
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
