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

final class TargetCrystalShaderCompileTest {
    private static final Path SHADERS = Path.of("src/main/resources/assets/combatant/shaders");

    @Test
    void compilesCrystalAndHaloVariantsForOpenGlAndVulkanSdrHdr() throws Exception {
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

                String crystalVertex = expand("world/effects/world_totem_burst.vert", new HashSet<>());
                String crystalFragment = expand("world/effects/world_target_crystal.frag", new HashSet<>());
                String haloVertex = expand("common/texture/pos_tex_color.vert", new HashSet<>());
                String haloFragment = expand("world/effects/world_target_crystal_halo.frag", new HashSet<>());

                for (boolean hdr : new boolean[]{false, true}) {
                    String crystalDefines = hdr
                            ? "#define COMBATANT_HDR_MANAGED_COLOR\n#define COMBATANT_SCENE_LINEAR_COLOR\n"
                            + "#define COMBATANT_HDR_DISPLAY_OPACITY\n"
                            : "";
                    compile(compiler, options, "world_target_crystal.vert", crystalVertex,
                            shaderc_vertex_shader, vulkan, crystalDefines);
                    compile(compiler, options, "world_target_crystal.frag", crystalFragment,
                            shaderc_fragment_shader, vulkan, crystalDefines);

                    String haloDefines = hdr
                            ? "#define COMBATANT_HDR_MANAGED_COLOR\n#define COMBATANT_SCENE_LINEAR_COLOR\n"
                            : "";
                    compile(compiler, options, "world_target_crystal_halo.vert", haloVertex,
                            shaderc_vertex_shader, vulkan, haloDefines);
                    compile(compiler, options, "world_target_crystal_halo.frag", haloFragment,
                            shaderc_fragment_shader, vulkan, haloDefines);
                }
            }
        } finally {
            if (options != 0L) shaderc_compile_options_release(options);
            if (compiler != 0L) shaderc_compiler_release(compiler);
        }
    }

    @Test
    void crystalAndHaloSourceKeepLocalMaterialContract() throws Exception {
        String crystal = Files.readString(SHADERS.resolve("world/effects/world_target_crystal.frag"));
        String halo = Files.readString(SHADERS.resolve("world/effects/world_target_crystal_halo.frag"));
        String pipelines = Files.readString(Path.of(
                "src/main/java/combatant/client/render/engine/pipeline/world/WorldRenderPipelines.java"));

        assertTrue(crystal.contains("const float FRESNEL_F0 = 0.04;"));
        assertTrue(crystal.contains("pow(1.0 - ndv, 5.0)"));
        assertTrue(crystal.contains("backFace"));
        assertTrue(crystal.contains("keyDir"));
        assertTrue(crystal.contains("fillDir"));
        assertTrue(crystal.contains("facetContrast"));
        assertTrue(crystal.contains("fresnelFinish"));
        assertTrue(crystal.contains("emissiveFinish"));
        assertTrue(crystal.contains("combatantMaterialColor(vec3(1.0, 0.075, 0.055))"));
        assertFalse(crystal.contains("texture("), "crystal material must not sample scene textures");
        assertFalse(crystal.contains("u_Scene"));
        assertTrue(halo.contains("if (d2 >= 1.0) discard;"));
        assertTrue(halo.contains("exp(-d2 * 3.2)"));
        assertFalse(halo.contains("texture("), "local halo needs no mask blur or scene sample");
        assertFalse(halo.contains("u_Scene"));

        String crystalNoDepth = pipelineBlock(pipelines, "WORLD_TARGET_CRYSTAL");
        String crystalDepth = pipelineBlock(pipelines, "WORLD_TARGET_CRYSTAL_DEPTH");
        String haloNoDepth = pipelineBlock(pipelines, "WORLD_TARGET_CRYSTAL_HALO");
        String haloDepth = pipelineBlock(pipelines, "WORLD_TARGET_CRYSTAL_HALO_DEPTH");
        assertTrue(crystalNoDepth.contains("NO_DEPTH_TEST"));
        assertTrue(crystalNoDepth.contains("withDepthWrite(false)"));
        assertTrue(crystalDepth.contains("GEQUAL_DEPTH_TEST"));
        assertTrue(crystalDepth.contains("withDepthWrite(false)"));
        assertTrue(crystalNoDepth.contains("withFragmentShader(shader(\"world/effects/world_target_crystal.frag\"))"));
        assertTrue(crystalDepth.contains("withFragmentShader(shader(\"world/effects/world_target_crystal.frag\"))"));
        assertTrue(haloNoDepth.contains("NO_DEPTH_TEST"));
        assertTrue(haloDepth.contains("GEQUAL_DEPTH_TEST"));
        assertTrue(haloNoDepth.contains("ALPHA_ADDITIVE"));
        assertTrue(haloDepth.contains("ALPHA_ADDITIVE"));
        assertTrue(haloNoDepth.contains("withDepthWrite(false)"));
        assertTrue(haloDepth.contains("withDepthWrite(false)"));
        assertFalse(crystal.contains("PostFX"));
    }

    @Test
    void schlickFresnelAndHaloFalloffMatchReferencedValues() {
        assertEquals(0.04f, schlick(1.0f), 1e-6f);
        assertEquals(0.042069f, schlick((float) Math.cos(Math.PI / 4.0)), 1e-4f);
        assertEquals(0.606870f, schlick(0.1f), 1e-4f);
        assertEquals(1.0f, schlick(0.0f), 1e-6f);
        // Faceted default (strength 1) has low frontal reflectance and a strong grazing rim.
        assertTrue(schlick(0.0f) * 0.20f > 20.0f * schlick(1.0f) * 0.20f);
        float frontFacet = facetLight(0.0f, 0.0f, 1.0f);
        float keySideFacet = facetLight(-1.0f, 0.0f, 0.0f);
        float fillSideFacet = facetLight(1.0f, 0.0f, 0.0f);
        assertTrue(Math.abs(frontFacet - keySideFacet) > 0.20f);
        assertTrue(Math.abs(frontFacet - fillSideFacet) > 0.20f);
        assertTrue(Math.abs(keySideFacet - fillSideFacet) > 0.03f);

        float center = haloShape(0.0f);
        float inner = haloShape(0.5f);
        float skirt = haloShape(0.8f);
        float edge = haloShape(1.0f);
        assertEquals(1.0f, center, 1e-6f);
        assertTrue(center > inner && inner > skirt && skirt > edge);
        assertTrue(skirt > 0.0f, "soft skirt remains visible behind the silhouette");
        assertEquals(0.0f, edge, 1e-6f);
    }

    private static String pipelineBlock(String source, String name) {
        int field = source.indexOf("public static final RenderPipeline " + name + " =");
        assertTrue(field >= 0, name);
        int next = source.indexOf("public static final RenderPipeline ", field + 1);
        return source.substring(field, next < 0 ? source.length() : next);
    }

    private static float facetLight(float nx, float ny, float nz) {
        float keyLength = (float) Math.sqrt(0.38f * 0.38f + 0.62f * 0.62f + 0.68f * 0.68f);
        float fillLength = (float) Math.sqrt(0.64f * 0.64f + 0.22f * 0.22f + 0.74f * 0.74f);
        float key = Math.max(0.0f, (nx * -0.38f + ny * 0.62f + nz * 0.68f) / keyLength);
        float fill = Math.max(0.0f, (nx * 0.64f + ny * -0.22f + nz * 0.74f) / fillLength);
        return 0.30f + 0.56f * key + 0.22f * fill;
    }

    private static float schlick(float ndv) {
        float grazing = (float) Math.pow(1.0f - ndv, 5.0);
        return 0.04f + (1.0f - 0.04f) * grazing;
    }

    private static float haloShape(float d) {
        if (d >= 1.0f) return 0.0f;
        float d2 = d * d;
        float skirt = (float) Math.exp(-d2 * 3.2f);
        float inner = 1.0f - smoothstep(0.0f, 0.48f, d);
        float edge = 1.0f - smoothstep(0.58f, 1.0f, d);
        return Math.max(0.0f, Math.min(1.0f, (skirt * 0.62f + inner * 0.38f) * edge));
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0f - 2.0f * t);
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
