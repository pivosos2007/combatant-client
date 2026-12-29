/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.shader;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import combatant.client.render.engine.pipeline.BlendFunctions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static combatant.client.render.engine.pipeline.world.WorldRenderPipelines.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

final class TargetCrystalShaderCompileTest {
    private static final Path SHADERS = Path.of("src/main/resources/assets/combatant/shaders");

    @Test
    void compilesCrystalFaceEdgeAndHaloVariantsForOpenGlAndVulkanSdrHdr() throws Exception {
        long compiler = shaderc_compiler_initialize();
        long options = shaderc_compile_options_initialize();
        try {
            assertNotEquals(0L, compiler);
            assertNotEquals(0L, options);
            shaderc_compile_options_set_auto_bind_uniforms(options, true);
            shaderc_compile_options_set_auto_map_locations(options, true);
            for (boolean vulkan : new boolean[]{false, true}) {
                shaderc_compile_options_set_target_env(options,
                        vulkan ? shaderc_target_env_vulkan : shaderc_target_env_opengl,
                        vulkan ? shaderc_env_version_vulkan_1_2 : shaderc_env_version_opengl_4_5);

                String crystalVertex = expand("world/effects/world_target_crystal.vert", new HashSet<>());
                String faceFragment = expand("world/effects/world_target_crystal.frag", new HashSet<>());
                String edgeFragment = expand("world/effects/world_target_crystal_edge.frag", new HashSet<>());
                String haloVertex = expand("common/texture/pos_tex_color.vert", new HashSet<>());
                String haloFragment = expand("world/effects/world_target_crystal_halo.frag", new HashSet<>());

                for (boolean hdr : new boolean[]{false, true}) {
                    String faceDefines = hdr
                            ? "#define COMBATANT_HDR_MANAGED_COLOR\n#define COMBATANT_SCENE_LINEAR_COLOR\n"
                            + "#define COMBATANT_HDR_DISPLAY_OPACITY\n"
                            : "";
                    compile(compiler, options, "world_target_crystal.vert", crystalVertex,
                            shaderc_vertex_shader, vulkan, faceDefines);
                    compile(compiler, options, "world_target_crystal.frag", faceFragment,
                            shaderc_fragment_shader, vulkan, faceDefines);

                    String additiveDefines = hdr
                            ? "#define COMBATANT_HDR_MANAGED_COLOR\n#define COMBATANT_SCENE_LINEAR_COLOR\n"
                            : "";
                    compile(compiler, options, "world_target_crystal_edge.vert", crystalVertex,
                            shaderc_vertex_shader, vulkan, additiveDefines);
                    compile(compiler, options, "world_target_crystal_edge.frag", edgeFragment,
                            shaderc_fragment_shader, vulkan, additiveDefines);
                    compile(compiler, options, "world_target_crystal_halo.vert", haloVertex,
                            shaderc_vertex_shader, vulkan, additiveDefines);
                    compile(compiler, options, "world_target_crystal_halo.frag", haloFragment,
                            shaderc_fragment_shader, vulkan, additiveDefines);
                }
            }
        } finally {
            if (options != 0L) shaderc_compile_options_release(options);
            if (compiler != 0L) shaderc_compiler_release(compiler);
        }
    }

    @Test
    void crystalPassesBlendWithoutOverwritingSceneDepth() {
        checkPair(WORLD_TARGET_CRYSTAL, WORLD_TARGET_CRYSTAL_DEPTH, BlendFunctions.ALPHA);
        checkPair(WORLD_TARGET_CRYSTAL_EDGE, WORLD_TARGET_CRYSTAL_EDGE_DEPTH, BlendFunctions.ALPHA_ADDITIVE);
        checkPair(WORLD_TARGET_CRYSTAL_HALO, WORLD_TARGET_CRYSTAL_HALO_DEPTH, BlendFunctions.ALPHA_ADDITIVE);
    }

    private static void checkPair(RenderPipeline overlay, RenderPipeline occluded, BlendFunction blend) {
        assertNull(overlay.getDepthStencilState());
        var depth = occluded.getDepthStencilState();
        assertNotNull(depth);
        assertEquals(CompareOp.GREATER_THAN_OR_EQUAL, depth.depthTest());
        assertFalse(depth.writeDepth());
        assertEquals(overlay.getShaders(), occluded.getShaders());
        assertEquals(blend, overlay.getColorTargetStates().getFirst().blendFunction().orElseThrow());
        assertEquals(blend, occluded.getColorTargetStates().getFirst().blendFunction().orElseThrow());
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
