/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.hdr;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.ItemRenderPipelineVariant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

final class HdrShaderTest {
    @Test
    void transferRoundTripAndLinearBlend() {
        for (int i = 0; i <= 255; i++) {
            float encoded = i / 255f;
            assertEquals(encoded, SceneColor.linearToSrgb(SceneColor.srgbToLinear(encoded)), 2e-6f);
        }
        assertEquals(0.21404114f, SceneColor.srgbToLinear(.5f), 1e-6f);
        assertEquals(.7353569f, SceneColor.linearToSrgb(.5f), 1e-6f);
        assertTrue(SceneColor.linearToSrgb(4f) > 1f);
    }

    @Test
    void compilesSceneVariantsForOpenGlAndVulkan() throws Exception {
        String functions = resource("assets/combatant/shaders/include/shared/scene_color.glsl");
        String oitDefines = RenderPipelines.OIT_ACCUMULATE_SNIPPET.shaderDefines().orElseThrow().asSourceDirectives();
        List<String> shaders = List.of("sky", "stars", "clouds", "entity", "block", "terrain",
                "particle", "world_border", "rendertype_end_portal", "rendertype_lines", "position",
                "position_color", "position_tex", "position_tex_color", "rendertype_beacon_beam",
                "rendertype_crumbling", "rendertype_entity_shadow", "rendertype_leash",
                "rendertype_lightning", "text", "glint", "item");
        long compiler = shaderc_compiler_initialize();
        long options = shaderc_compile_options_initialize();
        try {
            shaderc_compile_options_set_auto_bind_uniforms(options, true);
            shaderc_compile_options_set_auto_map_locations(options, true);
            for (boolean vulkan : new boolean[]{false, true}) {
                shaderc_compile_options_set_target_env(options,
                        vulkan ? shaderc_target_env_vulkan : shaderc_target_env_opengl,
                        vulkan ? shaderc_env_version_vulkan_1_2 : shaderc_env_version_opengl_4_5);
                for (String name : shaders) {
                    String source = expand("assets/minecraft/shaders/core/" + name + ".fsh", new HashSet<>());
                    String defines = name.equals("rendertype_end_portal")
                            ? RenderPipelines.endPortal(new RenderPipelines.EndPortalParameters(false, false))
                                    .getShaderDefines().asSourceDirectives()
                            : "";
                    compile(compiler, options, name, HdrShaderSources.linearize(source, functions), defines);
                    // 26.4.1 OIT shaders use Vulkan-only subpassInput declarations and input_attachment_index.
                    if (vulkan && source.contains("sampleColorForAccumulation")) {
                        compile(compiler, options, name + " OIT", HdrShaderSources.linearize(source, functions),
                                oitDefines);
                        compile(compiler, options, name + " additive OIT", HdrShaderSources.linearize(source, functions),
                                oitDefines + "#define OIT_ADDITIVE\n");
                    }
                }
                for (String path : List.of("assets/sodium/shaders/blocks/block_layer_opaque.fsh",
                        "assets/combatant/shaders/core/entity_dither.fsh", "assets/combatant/shaders/sodium/block_layer_opaque.fsh", "assets/combatant/shaders/common/geometry/pos_color.frag")) {
                    String source = HdrShaderSources.linearize(expand(path, new HashSet<>()), functions);
                    compile(compiler, options, path, source, "#define USE_FOG\n");
                    if (vulkan && !path.endsWith("common/geometry/pos_color.frag")) compile(compiler, options, path + " OIT", source,
                            "#define USE_FOG\n" + oitDefines);
                }
                compileItemPermutations(compiler, options, functions, vulkan);
                compileWorldMaterials(compiler, options, functions);
                for (String name : List.of("postprocess/copy/scene_present.frag", "world/environment/dream_sky_present.frag",
                        "world/environment/dream_cloud_composite.frag", "world/environment/dream_cloud_composite_hdr.frag", "world/environment/reimagined_skybox.frag")) {
                    compile(compiler, options, name, expand("assets/combatant/shaders/" + name, new HashSet<>()), "");
                }
                try (var files = Files.list(Path.of("src/main/resources/assets/combatant/shaders/hdr"))) {
                    for (Path file : files.toList()) {
                        compile(compiler, options, file.toString(), Files.readString(file), "");
                    }
                }
            }
        } finally {
            shaderc_compile_options_release(options);
            shaderc_compiler_release(compiler);
        }
    }

    private static void compileWorldMaterials(long compiler, long options, String functions) throws Exception {
        String pipelines = Files.readString(Path.of(
                "src/modules/client/src/main/java/combatant/client/render/engine/pipeline/world/WorldRenderPipelines.java"));
        var fragments = Pattern.compile("\\.withFragmentShader\\(shader\\(\"([^\"]+)\"\\)\\)(.*?)\\.build\\(\\)",
                Pattern.DOTALL).matcher(pipelines);
        var permutations = new HashSet<String>();
        int count = 0;
        while (fragments.find()) {
            String name = fragments.group(1);
            String state = fragments.group(2);
            String defines = "";
            String source = expand("assets/combatant/shaders/" + name, new HashSet<>());
            if (state.contains("HdrPipelineVariants.MANAGED_COLOR")) {
                defines += "#define " + HdrPipelineVariants.LINEAR_COLOR + "\n";
                if (state.contains("BlendFunction.TRANSLUCENT") || state.contains("withBlend(BlendFunctions.ALPHA)")) {
                    defines += "#define " + HdrPipelineVariants.DISPLAY_OPACITY + "\n";
                }
            } else if (!state.contains("HdrPipelineVariants.DATA_OUTPUT")) {
                source = HdrShaderSources.linearize(source, functions);
                defines += "#define " + HdrPipelineVariants.LEGACY_COLOR + "\n";
            }
            if (state.contains("TRANSLUCENT_PREMULTIPLIED_ALPHA")) {
                defines += "#define " + HdrPipelineVariants.PREMULTIPLIED_COLOR + "\n";
            }
            if (!permutations.add(name + defines)) continue;
            compile(compiler, options, name + " HDR", source, defines);
            compile(compiler, options, name + " SDR", expand("assets/combatant/shaders/" + name, new HashSet<>()), "");
            count++;
        }
        assertTrue(count >= 20, "world material matrix must include managed and numeric outputs");
        compile(compiler, options, "legacy premultiplied texture",
                HdrShaderSources.linearize(expand("assets/combatant/shaders/common/texture/pos_tex_color.frag", new HashSet<>()), functions),
                "#define " + HdrPipelineVariants.LEGACY_COLOR + "\n#define " + HdrPipelineVariants.PREMULTIPLIED_COLOR + "\n");
        for (String name : List.of("common/geometry/asset_compat.frag", "entity/rig/rig_trail_classic.frag", "entity/rig/rig_entity_cutout.frag",
                "entity/rig/rig_entity_translucent.frag", "entity/rig/rig_player_lit_cutout.frag", "entity/rig/rig_player_lit_translucent.frag",
                "postprocess/distortion/jump_shockwave.frag", "postprocess/distortion/blast_shockwave.frag", "postprocess/distortion/orbit_gravity.frag", "world/effects/world_mask_distortion.frag")) {
            String source = expand("assets/combatant/shaders/" + name, new HashSet<>());
            compile(compiler, options, name, source,
                    "#define COMBATANT_RIG_SCENE_LINEAR\n#define " + HdrPipelineVariants.LINEAR_COLOR + "\n"
                            + (name.equals("entity/rig/rig_trail_classic.frag") ? "#define " + HdrPipelineVariants.DISPLAY_OPACITY + "\n" : ""));
            compile(compiler, options, name + " SDR", source, "");
        }
    }

    private static void compileItemPermutations(long compiler, long options, String functions, boolean vulkan)
            throws Exception {
        List<ItemEntry> entries = new ArrayList<>();
        for (var variant : List.of(ItemRenderPipelineVariant.CUTOUT,
                ItemRenderPipelineVariant.CUTOUT_GLINT, ItemRenderPipelineVariant.CUTOUT_GLINT_SPECIAL,
                ItemRenderPipelineVariant.TRANSLUCENT, ItemRenderPipelineVariant.TRANSLUCENT_GLINT,
                ItemRenderPipelineVariant.TRANSLUCENT_GLINT_SPECIAL)) {
            entries.add(new ItemEntry(item(variant, null), List.of(SceneColor.FORMAT), false));
        }
        if (vulkan) {
            for (var variant : List.of(ItemRenderPipelineVariant.TRANSLUCENT,
                    ItemRenderPipelineVariant.TRANSLUCENT_GLINT,
                    ItemRenderPipelineVariant.TRANSLUCENT_GLINT_SPECIAL)) {
                entries.add(new ItemEntry(item(variant, OitStage.DEPTH_BOUNDS),
                        oitFormats(OitStage.DEPTH_BOUNDS), true));
                entries.add(new ItemEntry(item(variant, OitStage.TRANSMITTANCE),
                        oitFormats(OitStage.TRANSMITTANCE), true));
                entries.add(new ItemEntry(item(variant, OitStage.ACCUMULATE),
                        List.of(SceneColor.FORMAT), true));
            }
        }
        String vertex = expand("assets/minecraft/shaders/core/item.vsh", new HashSet<>());
        String fragment = expand("assets/minecraft/shaders/core/item.fsh", new HashSet<>());
        for (ItemEntry entry : entries) {
            var pipeline = entry.pipeline();
            var variant = HdrPipelineVariants.variantFor(pipeline, entry.formats(), !entry.oit());
            String defines = variant.getShaderDefines().asSourceDirectives();
            String converted = variant.getShaderDefines().flags().contains(HdrPipelineVariants.LEGACY_COLOR)
                    ? HdrShaderSources.linearize(fragment, functions) : fragment;
            compile(compiler, options, variant.getLocation() + ".vsh", vertex, defines);
            compile(compiler, options, variant.getLocation() + ".fsh", converted, defines);
        }
    }

    private static RenderPipeline item(ItemRenderPipelineVariant variant, OitStage stage) {
        return RenderPipelines.item(new RenderPipelines.ItemParameters(variant, stage));
    }

    private static List<GpuFormat> oitFormats(OitStage stage) {
        RenderPassLayout layout = RenderPassLayouts.OIT;
        RenderPassLayout.Subpass subpass = stage.subpass();
        List<GpuFormat> formats = new ArrayList<>();
        for (int slot = 0; slot < subpass.colorAttachments().size(); slot++) {
            int physical = subpass.colorAttachments().getByte(slot);
            formats.add(physical < 0 ? null : layout.attachmentFormats().get(physical));
        }
        return formats;
    }

    private record ItemEntry(RenderPipeline pipeline, List<GpuFormat> formats, boolean oit) {}
    private static void compile(long compiler, long options, String name, String source, String defines) {
        source = source.replaceFirst("#version [^\\n]+", "#version 460 core\n" + defines);
        long result = shaderc_compile_into_spv(compiler, source,
                name.endsWith(".comp") ? shaderc_compute_shader
                        : name.endsWith(".vsh") ? shaderc_vertex_shader : shaderc_fragment_shader, name, "main", options);
        assertNotEquals(0, result);
        try {
            assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                    name + ": " + shaderc_result_get_error_message(result));
        } finally {
            shaderc_result_release(result);
        }
    }

    private static String expand(String path, Set<String> included) throws Exception {
        String source = resource(path);
        var matcher = Pattern.compile("(?m)^\\s*#include\\s+([<\"])([^>\"]+)[>\"]").matcher(source);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(2);
            String include;
            if (matcher.group(1).equals("\"")) {
                include = Path.of(path).getParent().resolve(name).normalize().toString().replace('\\', '/');
            } else {
                String[] parts = name.split(":", 2);
                include = "assets/" + parts[0] + "/"
                        + (parts[1].startsWith("shaders/") ? parts[1] : "shaders/include/" + parts[1]);
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(included.add(include) ? expand(include, included) : ""));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String resource(String path) throws Exception {
        Path local = Path.of("src/main/resources", path);
        if (Files.isRegularFile(local)) return Files.readString(local);
        try (var stream = HdrShaderTest.class.getClassLoader().getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
