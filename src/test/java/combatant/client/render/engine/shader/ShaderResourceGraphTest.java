/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.shader;

import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;

final class ShaderResourceGraphTest {
    @Test
    void everyRegisteredPipelineResolvesItsShaderResources() {
        var pipelines = CombatantRenderPipelines.all();
        assertFalse(pipelines.isEmpty(), "Generated pipeline index was not loaded");
        ResourceManager resources = filesystemResources();
        for (var pipeline : pipelines) {
            assertFalse(pipeline.getShaders().isEmpty(), pipeline.getLocation().toString());
            pipeline.getShaders().forEach((stage, id) -> {
                if (!id.getNamespace().equals("combatant")) return;
                String source = assertDoesNotThrow(() -> CombatantShaderSources.load(resources, id, stage),
                        pipeline.getLocation() + " / " + stage + " / " + id);
                assertFalse(source.contains("#include"), id.toString());
                assertEquals(1, occurrences(source, "#version"), id.toString());
            });
        }
    }

    @Test
    void relocatedNativeStagesAndTheirRelativeIncludesResolve() throws Exception {
        Path root = Path.of("src/main/resources/assets/combatant/shaders");
        ResourceManager resources = filesystemResources();
        try (var files = Files.walk(root)) {
            for (Path path : files.filter(Files::isRegularFile).toList()) {
                String name = path.getFileName().toString();
                int dot = name.lastIndexOf('.');
                if (dot < 0) continue;
                String extension = name.substring(dot);
                if (!java.util.Set.of(".comp", ".geom", ".tesc", ".tese").contains(extension)) continue;
                String relative = root.relativize(path).toString().replace('\\', '/');
                Identifier id = Identifier.fromNamespaceAndPath("combatant", relative);
                String source = assertDoesNotThrow(() -> CombatantShaderSources.loadNativeStage(resources, id, extension), relative);
                assertFalse(source.contains("#include"), relative);
                assertEquals(1, occurrences(source, "#version"), relative);
            }
        }
    }

    @Test
    void nestedAbsoluteAndRelativeIncludesDeduplicateAndRestoreLineNumbers() throws Exception {
        Map<String, String> contents = Map.of(
                "shaders/ui/includes/local.glsl", "#include <combatant:shared/shared.glsl>\nfloat localValue;\n",
                "shaders/include/shared/shared.glsl", "float sharedValue;\n");
        ResourceManager resources = memoryResources(contents);
        String source = "#version 330 core\n#include \"../includes/local.glsl\"\n"
                + "#include <combatant:shaders/include/shared/shared.glsl>\nvoid main() {}\n";
        String expanded = CombatantShaderSources.expandIncludes(resources,
                Identifier.fromNamespaceAndPath("combatant", "shaders/ui/geometry/test.frag"), source, new HashSet<>());
        assertTrue(expanded.startsWith("#version 330 core\n"));
        assertEquals(1, occurrences(expanded, "float sharedValue;"));
        assertEquals(1, occurrences(expanded, "float localValue;"));
        assertTrue(expanded.contains("#line 3\n"));
        assertFalse(expanded.contains("#include"));
    }

    @Test
    void combinedGlassVariantsExpandFromTheRelocatedBase() {
        Identifier base = Identifier.fromNamespaceAndPath("combatant", "shaders/ui/glass/ui_liquid_glass_batch.frag");
        for (boolean analytic : new boolean[]{false, true}) {
            for (boolean underlay : new boolean[]{false, true}) {
                Identifier id = analytic ? CombatantShaderSources.analyticClipVariantId(base) : base;
                if (underlay) id = CombatantShaderSources.uiUnderlayVariantId(id);
                String source = CombatantShaderSources.load(filesystemResources(), id);
                assertEquals(analytic, source.contains("#define COMBATANT_ANALYTIC_CLIP 1"));
                assertEquals(underlay, source.contains("#define COMBATANT_UI_UNDERLAY 1"));
                assertEquals(1, occurrences(source, "#version"));
                assertFalse(source.contains("#include"));
            }
        }
    }

    private static ResourceManager filesystemResources() {
        return resources(id -> {
            Path path = Path.of("src/main/resources/assets", id.getNamespace(), id.getPath());
            if (Files.isRegularFile(path)) return Optional.of(new Resource(null, () -> Files.newInputStream(path)));
            String resource = "assets/" + id.getNamespace() + "/" + id.getPath();
            var url = ShaderResourceGraphTest.class.getClassLoader().getResource(resource);
            return url != null ? Optional.of(new Resource(null, url::openStream)) : Optional.empty();
        });
    }

    private static ResourceManager memoryResources(Map<String, String> sources) {
        return resources(id -> Optional.ofNullable(sources.get(id.getPath())).map(source ->
                new Resource(null, () -> new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)))));
    }

    private static ResourceManager resources(java.util.function.Function<Identifier, Optional<Resource>> lookup) {
        return (ResourceManager) Proxy.newProxyInstance(ResourceManager.class.getClassLoader(),
                new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getResource")) return lookup.apply((Identifier) args[0]);
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private static int occurrences(String source, String needle) {
        return (source.length() - source.replace(needle, "").length()) / needle.length();
    }
}
