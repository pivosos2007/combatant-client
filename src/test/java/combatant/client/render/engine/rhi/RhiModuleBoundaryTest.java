/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

final class RhiModuleBoundaryTest {
    private static final Pattern DISALLOWED_SOURCE_REFERENCE = Pattern.compile(
            "combatant\\.client\\.(?!render\\.engine\\.(?:rhi|framegraph)\\b|util\\.logging\\.[A-Za-z0-9_]+\\b)[A-Za-z0-9_.]+");
    private static final Pattern DISALLOWED_BYTECODE_REFERENCE = Pattern.compile(
            "combatant/client/(?!render/engine/(?:rhi|framegraph)/|util/logging/[A-Za-z0-9_$]+)[A-Za-z0-9_/$]+");
    private static final Pattern DIRECT_LOGGER_REFERENCE = Pattern.compile(
            "org\\.slf4j|LoggerFactory|private\\s+static\\s+final\\s+Logger\\b");
    private static final List<String> MOVED_CLASSES = List.of(
            "rhi.shader.AdvancedShaderBackend",
            "rhi.shader.PatchDrawCommand",
            "rhi.shader.ReadOnlyTableBinding",
            "rhi.shader.RhiValidation",
            "rhi.resource.ReadOnlyTableArena",
            "rhi.resource.TexturePool",
            "rhi.resource.NativeMeshPipelineCache",
            "rhi.resource.RenderResourceStatsSnapshot",
            "rhi.uniform.CombatantUniformAllocator");

    @Test
    void rhiAndFrameGraphSourcesHaveNoUpperProjectDependencies() throws Exception {
        Path mainRoot = repoRoot().resolve("src/main/java");
        List<Path> sources = new ArrayList<>();
        try (InputStream manifest = RhiModuleBoundaryTest.class.getResourceAsStream(
                "/combatant/rhi-boundary-sources.txt")) {
            assertNotNull(manifest, "Missing RHI source manifest");
            for (String relative : new String(manifest.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (relative.isBlank() || relative.startsWith("#")) continue;
                sources.add(mainRoot.resolve(relative.trim()));
            }
        }
        assertFalse(sources.isEmpty(), "RHI source tree missing");
        for (Path source : sources) {
            assertTrue(Files.isRegularFile(source), "Missing RHI source: " + source);
            String text = Files.readString(source, StandardCharsets.UTF_8);
            Matcher matcher = DISALLOWED_SOURCE_REFERENCE.matcher(text);
            if (matcher.find()) {
                fail(source + " references upper-layer or client type " + matcher.group());
            }
            if (DIRECT_LOGGER_REFERENCE.matcher(text).find()) {
                fail(source + " must log through DebugLog instead of SLF4J");
            }
        }

        Path engineRoot = mainRoot.resolve("combatant/client/render/engine");
        Path rhiRoot = engineRoot.resolve("rhi");
        for (String relative : MOVED_CLASSES) {
            Path rhiSource = engineRoot.resolve(relative.replace('.', '/') + ".java");
            assertTrue(Files.isRegularFile(rhiSource), "expected RHI-owned source: " + rhiSource);
            assertTrue(rhiSource.startsWith(rhiRoot), "RHI class must live in the rhi package: " + rhiSource);
        }
    }

    @Test
    void compiledRhiContractsAndPlannersKeepTheSameBoundary() throws Exception {
        List<String> classes = new ArrayList<>();
        for (String moved : MOVED_CLASSES) classes.add("combatant.client.render.engine." + moved);
        classes.addAll(List.of(
                "combatant.client.render.engine.framegraph.FrameGraphPhysicalPlanner",
                "combatant.client.render.engine.framegraph.FrameGraphPhysicalPlan",
                "combatant.client.render.engine.rhi.resource.FrameGraphPhysicalResourcePool",
                "combatant.client.render.engine.rhi.backend.RhiPassAttachmentPlan",
                "combatant.client.render.engine.rhi.backend.RhiDrawBatchPlanner",
                "combatant.client.render.engine.rhi.backend.RhiDrawBindingPlan",
                "combatant.client.render.engine.rhi.scissor.RhiScissorPlan",
                "combatant.client.render.engine.rhi.resource.FramebufferPool"));
        ClassLoader loader = RhiModuleBoundaryTest.class.getClassLoader();
        for (String className : classes) {
            InputStream stream = loader.getResourceAsStream(className.replace('.', '/') + ".class");
            assertNotNull(stream, "missing compiled RHI class: " + className);
            byte[] bytes;
            try (InputStream input = stream) {
                bytes = input.readAllBytes();
            }
            String constantPool = new String(bytes, StandardCharsets.ISO_8859_1);
            Matcher matcher = DISALLOWED_BYTECODE_REFERENCE.matcher(constantPool);
            if (matcher.find()) {
                fail(className + " bytecode references client/upper-layer type " + matcher.group());
            }
            if (constantPool.contains("org/slf4j/")) {
                fail(className + " bytecode references SLF4J instead of DebugLog");
            }

        }
    }

    private static Path repoRoot() {
        Path directory = Path.of("").toAbsolutePath();
        while (directory != null) {
            if (Files.isRegularFile(directory.resolve("settings.gradle"))) return directory;
            directory = directory.getParent();
        }
        throw new AssertionError("Could not locate repository root from " + Path.of("").toAbsolutePath());
    }
}
