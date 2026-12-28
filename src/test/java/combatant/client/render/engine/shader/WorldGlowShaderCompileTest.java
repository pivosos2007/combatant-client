/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.shader;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

final class WorldGlowShaderCompileTest {
    private static final Path SHADERS = Path.of("src/main/resources/assets/combatant/shaders");

    @Test
    void compilesWorldGlowStylesAndRibbonsForOpenGlVulkanSdrHdr() throws Exception {
        long compiler = shaderc_compiler_initialize();
        long options = shaderc_compile_options_initialize();
        try {
            assertNotEquals(0L, compiler);
            assertNotEquals(0L, options);
            shaderc_compile_options_set_auto_bind_uniforms(options, true);
            shaderc_compile_options_set_auto_map_locations(options, true);
            String vertex = expand("world/effects/world_glow_surface.vert", new HashSet<>());
            String fragment = expand("world/effects/world_glow_surface.frag", new HashSet<>());
            assertFalse(vertex.contains("#include"));
            assertFalse(fragment.contains("#include"));
            for (boolean vulkan : new boolean[]{false, true}) {
                shaderc_compile_options_set_target_env(options,
                        vulkan ? shaderc_target_env_vulkan : shaderc_target_env_opengl,
                        vulkan ? shaderc_env_version_vulkan_1_2 : shaderc_env_version_opengl_4_5);
                for (boolean hdr : new boolean[]{false, true}) {
                    String defines = hdr
                            ? "#define COMBATANT_HDR_MANAGED_COLOR\n#define COMBATANT_SCENE_LINEAR_COLOR\n"
                            + "#define COMBATANT_HDR_DISPLAY_OPACITY\n"
                            : "";
                    compile(compiler, options, "world_glow_surface.vert", vertex,
                            shaderc_vertex_shader, vulkan, defines);
                    compile(compiler, options, "world_glow_surface.frag", fragment,
                            shaderc_fragment_shader, vulkan, defines);
                }
            }
        } finally {
            if (options != 0L) shaderc_compile_options_release(options);
            if (compiler != 0L) shaderc_compiler_release(compiler);
        }
    }

    @Test
    void blockStyleAndEdgeRibbonContractsStayIntegrated() throws Exception {
        String fragment = Files.readString(SHADERS.resolve("world/effects/world_glow_surface.frag"));
        String vertex = Files.readString(SHADERS.resolve("world/effects/world_glow_surface.vert"));
        String styles = Files.readString(SHADERS.resolve("world/includes/world_glow_block_styles.glsl"));
        String surfaces = Files.readString(Path.of(
                "src/main/java/combatant/client/render/engine/renderer/GlowSurfaces.java"));
        String pipelines = Files.readString(Path.of(
                "src/main/java/combatant/client/render/engine/pipeline/world/WorldRenderPipelines.java"));
        String blockHighlight = Files.readString(Path.of(
                "src/main/java/combatant/client/features/module/modules/visuals/BlockHighlight.java"));

        assertTrue(vertex.contains("layout (location = 5) in vec4 Params3;"));
        assertTrue(vertex.contains("v_Local = vec4(Position - Params3.xyz, Params3.w);"));
        assertTrue(fragment.contains("world/includes/world_glow_block_styles.glsl"));
        assertTrue(fragment.contains("if (preset >= 6)"));
        assertTrue(fragment.contains("ribbonEdge"));
        assertTrue(fragment.contains("lineThickness"));

        assertTrue(styles.contains("CombatantBlockGlow"));
        assertTrue(styles.contains("if (preset == 6)"));
        assertTrue(styles.contains("if (preset == 7)"));
        assertTrue(styles.contains("if (preset == 8)"));
        assertTrue(styles.contains("if (preset == 9)"));
        assertTrue(styles.contains("if (preset == 10)"));
        assertTrue(styles.contains("combatantBlockHue"));
        assertTrue(styles.contains("combatantMaterialColor"));

        assertTrue(surfaces.contains("PULSE_WAVE(\"pulse_wave\", 6)"));
        assertTrue(surfaces.contains("CLEAN(\"clean\", 11)"));
        assertTrue(surfaces.contains("projectedHalfWidthWorld"));
        String glowBlock = pipelineBlock(pipelines, "WORLD_GLOW_SURFACE");
        assertTrue(glowBlock.contains("CombatantVertexFormats.POS3_TEXTURE_COLOR_PARAMS3"));
        String depthBlock = pipelineBlock(pipelines, "WORLD_GLOW_SURFACE_DEPTH");
        assertTrue(depthBlock.contains("CombatantVertexFormats.POS3_TEXTURE_COLOR_PARAMS3"));
        assertTrue(blockHighlight.contains("glowPulseWidth.get()"));
        assertTrue(blockHighlight.contains("glowDistortion.get()"));
        assertTrue(blockHighlight.contains("glowChromatic.get()"));
    }

    private static String pipelineBlock(String source, String name) {
        int field = source.indexOf("public static final RenderPipeline " + name + " =");
        assertTrue(field >= 0, name);
        int next = source.indexOf("public static final RenderPipeline ", field + 1);
        return source.substring(field, next < 0 ? source.length() : next);
    }

    private static void compile(long compiler, long options, String name, String source,
                                int kind, boolean vulkan, String defines) {
        String version = (vulkan ? "#version 450 core\n" : "#version 330 core\n") + defines;
        String variant = source.replaceFirst("#version [^\\n]+", Matcher.quoteReplacement(version));
        long result = shaderc_compile_into_spv(compiler, variant, kind, name, "main", options);
        assertNotEquals(0L, result);
        try {
            assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                    name + " vulkan=" + vulkan + " defines=" + defines.replace('\n', ',')
                            + ": " + shaderc_result_get_error_message(result));
        } finally {
            shaderc_result_release(result);
        }
    }

    private static String expand(String path, Set<String> included) throws Exception {
        String source = Files.readString(SHADERS.resolve(path), StandardCharsets.UTF_8);
        var matcher = Pattern.compile("(?m)^\\s*#include\\s+([<\"])([^>\"]+)[>\"]").matcher(source);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(2);
            String include;
            if (matcher.group(1).equals("\"")) {
                include = Path.of(path).getParent().resolve(name).normalize().toString().replace('\\', '/');
            } else {
                String[] parts = name.split(":", 2);
                include = parts[1].startsWith("shaders/")
                        ? parts[1].substring("shaders/".length())
                        : "include/" + parts[1];
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(included.add(include) ? expand(include, included) : ""));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
