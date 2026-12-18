/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.shader;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

final class UiMaterialTextAndItemClipShaderCompileTest {
    private static final String[] FRAGMENTS = {
            "ui/text/text.frag",
            "ui/text/text_mask.frag",
            "ui/text/text_msdf.frag",
            "ui/text/text_outline.frag",
            "ui/geometry/rounded_rect_batch.frag",
            "ui/effects/rounded_rect_glow_batch.frag",
            "common/geometry/pos_color.frag",
            "common/texture/pos_tex_color_premultiplied.frag",
            "features/clickgui/map_tile_light.frag",
            "features/clickgui/map_tile_opaque.frag"
    };

    @Test
    void compilesOrdinaryAndSampledClipVariantsForBothBackends() {
        ResourceManager resources = (ResourceManager) Proxy.newProxyInstance(
                ResourceManager.class.getClassLoader(), new Class<?>[]{ResourceManager.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("getResource")) throw new UnsupportedOperationException(method.getName());
                    Identifier id = (Identifier) args[0];
                    Path path = Path.of("src/main/resources/assets", id.getNamespace(), id.getPath());
                    return Files.isRegularFile(path)
                            ? Optional.of(new Resource(null, () -> Files.newInputStream(path))) : Optional.empty();
                });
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
                for (String fragment : FRAGMENTS) {
                    for (boolean clipped : new boolean[]{false, true}) {
                        Identifier id = Identifier.fromNamespaceAndPath("combatant", "shaders/" + fragment);
                        if (clipped) id = CombatantShaderSources.analyticClipVariantId(id);
                        if (clipped && fragment.startsWith("features/clickgui/map_tile_")) {
                            String source = CombatantShaderSources.load(resources, id);
                            assertTrue(source.contains("color.a *= combatantClipCoverage(combatantClipDistance(combatantLogicalFragCoord()), logicalScale);"),
                                    id.toString());
                        }
                        compile(resources, compiler, options, id, shaderc_fragment_shader, vulkan);
                    }
                }
                shaderc_compile_options_set_auto_bind_uniforms(options, false);
                shaderc_compile_options_set_auto_map_locations(options, false);
                try {
                    compile(resources, compiler, options, nativeId("clip_textured.vert"),
                            shaderc_vertex_shader, vulkan);
                    compile(resources, compiler, options, nativeId("clip_blur.vert"),
                            shaderc_vertex_shader, vulkan);
                    compile(resources, compiler, options, nativeId("clip_colored.vert"),
                            shaderc_vertex_shader, vulkan);
                    Identifier outlineVertId = nativeId("clip_text_outline.vert");
                    if (vulkan) {
                        String outlineVertSource = CombatantShaderSources.load(resources, outlineVertId);
                        String injected = CombatantShaderSources.ensureVulkanMacro(outlineVertSource);
                        assertTrue(injected.contains("#define VULKAN 1"),
                                "ensureVulkanMacro must inject VULKAN for defined(VULKAN) in " + outlineVertId);
                    }
                    compile(resources, compiler, options, outlineVertId,
                            shaderc_vertex_shader, vulkan);
                    for (String transport : new String[]{"storage", "sampled"}) {
                        for (String family : new String[]{"rounded", "rounded_glow", "colored",
                                "text_bitmap", "text_mask", "text_msdf", "text_outline"}) {
                            compile(resources, compiler, options, nativeId("clip_" + family + "_" + transport + ".frag"),
                                    shaderc_fragment_shader, vulkan);
                        }
                        Identifier id = nativeId("clip_premultiplied_texture_" + transport + ".frag");
                        String source = CombatantShaderSources.load(resources, id);
                        // Premultiplied clipping must attenuate RGB as well as alpha.
                        assertTrue(source.contains("value *= coverage;"), id.toString());
                        compile(resources, compiler, options, id, shaderc_fragment_shader, vulkan);
                    }
                } finally {
                    shaderc_compile_options_set_auto_bind_uniforms(options, true);
                    shaderc_compile_options_set_auto_map_locations(options, true);
                }
            }
        } finally {
            if (options != 0L) shaderc_compile_options_release(options);
            if (compiler != 0L) shaderc_compiler_release(compiler);
        }
    }

    private static Identifier nativeId(String file) {
        return Identifier.fromNamespaceAndPath("combatant", "shaders/ui/native/" + file);
    }

    private static void compile(ResourceManager resources, long compiler, long options, Identifier id,
                                int kind, boolean vulkan) {
        String source = CombatantShaderSources.load(resources, id);
        assertFalse(source.contains("#include"), id.toString());
        if (vulkan) {
            source = source.replaceFirst("#version (330|420|430) core", "#version 450 core");
            source = CombatantShaderSources.ensureVulkanMacro(source);
        }
        long result = ShadercTestCompiler.compile(compiler, source, kind, id.toString(), "main", options);
        assertNotEquals(0L, result);
        try {
            assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                    id + " (vulkan=" + vulkan + "): " + shaderc_result_get_error_message(result));
        } finally {
            shaderc_result_release(result);
        }
    }
}
