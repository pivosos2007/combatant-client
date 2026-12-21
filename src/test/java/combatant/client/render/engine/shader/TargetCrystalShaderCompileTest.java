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
    void crystalMaterialContractKeepsOnlyTwoModesAndRealEdges() throws Exception {
        String face = Files.readString(SHADERS.resolve("world/effects/world_target_crystal.frag"));
        String edge = Files.readString(SHADERS.resolve("world/effects/world_target_crystal_edge.frag"));
        String halo = Files.readString(SHADERS.resolve("world/effects/world_target_crystal_halo.frag"));
        String vertex = Files.readString(SHADERS.resolve("world/effects/world_target_crystal.vert"));
        String pipelines = Files.readString(Path.of(
                "src/modules/client/src/main/java/combatant/client/render/engine/pipeline/world/WorldRenderPipelines.java"));
        String targetEsp = Files.readString(Path.of(
                "src/modules/features/module/src/main/java/combatant/client/features/module/modules/visuals/TargetESP.java"));
        String geometry = Files.readString(Path.of(
                "src/modules/features/module/src/main/java/combatant/client/features/module/modules/visuals/TargetCrystalGeometry.java"));
        String en = Files.readString(Path.of("src/main/resources/assets/combatant/lang/en_us.json"));
        String ru = Files.readString(Path.of("src/main/resources/assets/combatant/lang/ru_ru.json"));

        assertTrue(face.contains("const float FRESNEL_F0 = 0.04;"));
        assertTrue(face.contains("pow(1.0 - facing, 5.0)"));
        assertTrue(face.contains("keyDir"));
        assertTrue(face.contains("fillDir"));
        assertTrue(face.contains("fwidth(uv)"));
        assertTrue(face.contains("sideEdgePx"));
        assertTrue(face.contains("capEdgePx"));
        assertTrue(face.contains("faceKind"));
        assertTrue(face.contains("fresnelMode"));
        assertTrue(face.contains("emissiveMode"));
        assertTrue(face.contains("hitTint"));
        assertTrue(face.contains("combatantMaterialColor(vec3(1.0, 0.075, 0.055))"));
        assertTrue(face.contains("combatantMaterialOutput"));
        assertFalse(face.contains("spectral"), "spectral/dispersion imitation is removed");
        assertFalse(face.contains("internalBand"), "old procedural refraction bands are removed");
        assertFalse(face.contains("refraction"));
        assertFalse(face.contains("dispersion"));
        assertFalse(face.contains("texture("));
        assertFalse(face.contains("u_Scene"));
        assertFalse(face.contains("PostFX"));

        assertTrue(edge.contains("fwidth(v_TexCoord)"));
        assertTrue(edge.contains("centerPx"));
        assertTrue(edge.contains("core"));
        assertTrue(edge.contains("halo"));
        assertTrue(edge.contains("ribbonEdge"));
        assertTrue(edge.contains("silhouette"));
        assertTrue(edge.contains("intensity"));
        assertFalse(edge.contains("texture("));
        assertFalse(edge.contains("u_Scene"));

        assertTrue(halo.contains("exp(-d2 * 2.7)"));
        assertTrue(halo.contains("1.0 - smoothstep(0.55, 1.0, d)"));
        assertFalse(halo.contains("texture("));
        assertFalse(halo.contains("u_Scene"));
        assertTrue(vertex.contains("v_WorldPosition = Position;"));
        assertTrue(vertex.contains("v_WorldNormal = Params2.xyz;"));
        assertTrue(vertex.contains("layout(std140) uniform MeshData"));

        assertFalse(targetEsp.contains("FACETED"), "old mode is not on the active TargetESP path");
        assertTrue(targetEsp.contains("Finish.FRESNEL"));
        assertTrue(targetEsp.contains("TargetCrystalGeometry.layers("));
        assertTrue(geometry.contains("Finish.FRESNEL") && geometry.contains("Finish.EMISSIVE"));
        assertTrue(targetEsp.contains("WORLD_TARGET_CRYSTAL_EDGE_DEPTH"));
        assertTrue(targetEsp.contains("WORLD_TARGET_CRYSTAL_HALO_DEPTH"));
        assertEquals(2, TargetCrystalEnumOptions.count(geometry));
        assertTrue(geometry.contains("FRESNEL(0.0f, List.of(\"FACETED\"))"));
        assertFalse(en.contains("crystal_finish.option.FACETED"));
        assertFalse(ru.contains("crystal_finish.option.FACETED"));
        assertTrue(en.contains("setting.targetesp.crystal_finish.option.FRESNEL"));
        assertTrue(en.contains("setting.targetesp.crystal_finish.option.EMISSIVE"));
        assertTrue(ru.contains("setting.targetesp.crystal_finish.option.FRESNEL"));
        assertTrue(ru.contains("setting.targetesp.crystal_finish.option.EMISSIVE"));

        String crystalNoDepth = pipelineBlock(pipelines, "WORLD_TARGET_CRYSTAL");
        String crystalDepth = pipelineBlock(pipelines, "WORLD_TARGET_CRYSTAL_DEPTH");
        String edgeNoDepth = pipelineBlock(pipelines, "WORLD_TARGET_CRYSTAL_EDGE");
        String edgeDepth = pipelineBlock(pipelines, "WORLD_TARGET_CRYSTAL_EDGE_DEPTH");
        String haloNoDepth = pipelineBlock(pipelines, "WORLD_TARGET_CRYSTAL_HALO");
        String haloDepth = pipelineBlock(pipelines, "WORLD_TARGET_CRYSTAL_HALO_DEPTH");
        for (String block : new String[]{crystalNoDepth, crystalDepth, edgeNoDepth, edgeDepth}) {
            assertTrue(block.contains("withVertexShader(shader(\"world/effects/world_target_crystal.vert\"))"));
            assertFalse(block.contains("world_totem_burst.vert"));
            assertTrue(block.contains("withDepthWrite(false)"));
        }
        for (String block : new String[]{crystalNoDepth, crystalDepth, edgeNoDepth, edgeDepth,
                haloNoDepth, haloDepth}) {
            assertFalse(block.contains(".withSampler("), "crystal light uses no added texture");
            assertFalse(block.contains(".withUniform("), "crystal material adds no shared uniform buffer");
        }
        assertTrue(crystalNoDepth.contains("NO_DEPTH_TEST"));
        assertTrue(crystalDepth.contains("GEQUAL_DEPTH_TEST"));
        assertTrue(crystalNoDepth.contains("BlendFunctions.ALPHA)"));
        assertTrue(crystalDepth.contains("BlendFunctions.ALPHA)"));
        assertTrue(crystalNoDepth.contains("world/effects/world_target_crystal.frag"));
        assertTrue(crystalDepth.contains("world/effects/world_target_crystal.frag"));
        assertTrue(edgeNoDepth.contains("NO_DEPTH_TEST"));
        assertTrue(edgeDepth.contains("GEQUAL_DEPTH_TEST"));
        assertTrue(edgeNoDepth.contains("ALPHA_ADDITIVE"));
        assertTrue(edgeDepth.contains("ALPHA_ADDITIVE"));
        assertTrue(edgeNoDepth.contains("world/effects/world_target_crystal_edge.frag"));
        assertTrue(edgeDepth.contains("world/effects/world_target_crystal_edge.frag"));
        assertTrue(haloNoDepth.contains("NO_DEPTH_TEST"));
        assertTrue(haloDepth.contains("GEQUAL_DEPTH_TEST"));
        assertTrue(haloNoDepth.contains("ALPHA_ADDITIVE"));
        assertTrue(haloDepth.contains("ALPHA_ADDITIVE"));
        assertTrue(haloNoDepth.contains("world/effects/world_target_crystal_halo.frag"));
        assertTrue(haloDepth.contains("world/effects/world_target_crystal_halo.frag"));
    }

    private static final class TargetCrystalEnumOptions {
        static int count(String geometry) {
            int start = geometry.indexOf("enum Finish");
            int end = geometry.indexOf("record Placement", start);
            assertTrue(start >= 0 && end > start);
            String body = geometry.substring(start, end);
            var matcher = Pattern.compile("(?m)^\\s+(FRESNEL|EMISSIVE)\\(").matcher(body);
            int count = 0;
            while (matcher.find()) count++;
            return count;
        }
    }

    @Test
    void schlickFresnelEdgeFalloffAndHaloMatchReferencedValues() {
        assertEquals(0.04f, schlick(1.0f), 1e-6f);
        assertEquals(0.042069f, schlick((float) Math.cos(Math.PI / 4.0)), 1e-4f);
        assertEquals(0.606870f, schlick(0.1f), 1e-4f);
        assertEquals(1.0f, schlick(0.0f), 1e-6f);
        assertTrue(schlick(0.0f) > 20.0f * schlick(1.0f));

        float frontFacet = facetLight(0.0f, 0.0f, 1.0f);
        float keySideFacet = facetLight(-1.0f, 0.0f, 0.0f);
        float fillSideFacet = facetLight(1.0f, 0.0f, 0.0f);
        assertTrue(Math.abs(frontFacet - keySideFacet) > 0.20f);
        assertTrue(Math.abs(frontFacet - fillSideFacet) > 0.20f);
        assertTrue(Math.abs(keySideFacet - fillSideFacet) > 0.03f);

        assertEquals(1.0f, edgeCore(0.0f), 1e-6f);
        assertEquals(0.0f, edgeCore(2.2f), 1e-6f);
        assertTrue(edgeCore(0.5f) > edgeCore(1.2f));
        assertTrue(edgeCore(1.2f) > edgeCore(2.0f));
        assertTrue(edgeHalo(0.0f, 0.5f) > edgeHalo(1.0f, 0.5f));
        assertTrue(edgeHalo(1.0f, 0.5f) > edgeHalo(3.0f, 0.5f));
        assertEquals(0.0f, edgeHalo(1.0f, 0.0f), 1e-6f);
        assertEquals(0.0f, edgeHalo(1.0f, 1.0f), 1e-6f);

        float center = haloShape(0.0f);
        float middle = haloShape(0.5f);
        float skirt = haloShape(0.8f);
        float boundary = haloShape(1.0f);
        assertEquals(1.0f, center, 1e-6f);
        assertTrue(center > middle && middle > skirt && skirt > boundary);
        assertTrue(skirt > 0.0f);
        assertEquals(0.0f, boundary, 1e-6f);
    }

    private static String pipelineBlock(String source, String name) {
        int field = source.indexOf("public static final RenderPipeline " + name + " =");
        assertTrue(field >= 0, name);
        int next = source.indexOf("public static final RenderPipeline ", field + 1);
        return source.substring(field, next < 0 ? source.length() : next);
    }

    private static float facetLight(float nx, float ny, float nz) {
        float keyLength = (float) Math.sqrt(0.42f * 0.42f + 0.74f * 0.74f + 0.52f * 0.52f);
        float fillLength = (float) Math.sqrt(0.62f * 0.62f + 0.16f * 0.16f + 0.77f * 0.77f);
        float key = Math.max(0.0f, (nx * -0.42f + ny * 0.74f + nz * 0.52f) / keyLength);
        float fill = Math.max(0.0f, (nx * 0.62f + ny * -0.16f + nz * 0.77f) / fillLength);
        return 0.52f + 0.48f * key + 0.20f * fill;
    }

    private static float schlick(float facing) {
        float grazing = (float) Math.pow(1.0f - facing, 5.0);
        return 0.04f + (1.0f - 0.04f) * grazing;
    }

    private static float edgeCore(float px) {
        return 1.0f - smoothstep(0.55f, 2.1f, px);
    }

    private static float edgeHalo(float px, float uvY) {
        float ribbonEdge = smoothstep(0.0f, 0.24f, Math.min(uvY, 1.0f - uvY));
        return (float) Math.exp(-px * 0.26f) * ribbonEdge;
    }

    private static float haloShape(float d) {
        if (d >= 1.0f) return 0.0f;
        float d2 = d * d;
        return Math.max(0.0f, Math.min(1.0f, (float) Math.exp(-d2 * 2.7f)
                * (1.0f - smoothstep(0.55f, 1.0f, d))));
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
