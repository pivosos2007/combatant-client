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
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

final class UiNativeGlassTextShaderCompileTest {
    private static final String[] MATERIALS = {"glass", "glass_blend", "glass_negative",
            "glass_monochrome", "glass_mono_negative", "glass_duotone", "glass_solarize"};

    private static final String[] COLOR_FAMILIES = {"textured", "colored", "text_bitmap", "text_mask", "text_msdf", "text_outline"};
    private static final String[] FRAG_COLOR_FAMILIES = {"rounded", "textured_shape", "shape", "path", "primitive",
            "material_primitive", "material_textured_primitive"};

    @Test
    void compilesAllNativeSurfaceResponsePermutations() {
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
            // Native descriptor slots are explicit; automatic binding would hide mismatches.
            shaderc_compile_options_set_auto_bind_uniforms(options, false);
            shaderc_compile_options_set_auto_map_locations(options, false);
            for (boolean vulkan : new boolean[]{false, true}) {
                shaderc_compile_options_set_target_env(options,
                        vulkan ? shaderc_target_env_vulkan : shaderc_target_env_opengl,
                        vulkan ? shaderc_env_version_vulkan_1_2 : shaderc_env_version_opengl_4_5);
                Identifier vertex = Identifier.fromNamespaceAndPath("combatant", "shaders/ui/native/clip_textured.vert");
                compile(compiler, options, vertex, CombatantShaderSources.load(resources, vertex), shaderc_vertex_shader, vulkan);
                compileResponses(resources, compiler, options, vulkan, COLOR_FAMILIES, CombatantShaderSources.SurfaceOutput.COLOR);
                compileResponses(resources, compiler, options, vulkan, FRAG_COLOR_FAMILIES, CombatantShaderSources.SurfaceOutput.FRAG_COLOR);
                compileResponses(resources, compiler, options, vulkan, new String[]{"rounded_glow"},
                        CombatantShaderSources.SurfaceOutput.ALPHA_ADDITIVE_FRAG_COLOR);
                compileResponses(resources, compiler, options, vulkan, new String[]{"premultiplied_texture"},
                        CombatantShaderSources.SurfaceOutput.PREMULTIPLIED_COLOR);
                for (String material : MATERIALS) {
                    Identifier base = Identifier.fromNamespaceAndPath("combatant", "shaders/ui/text/text_msdf_" + material + ".frag");
                    for (boolean storage : new boolean[]{false, true}) {
                        Identifier id = CombatantShaderSources.nativeClipVariantId(base, storage);
                        String source = CombatantShaderSources.load(resources, id);
                        assertTrue(source.startsWith(storage ? "#version 430 core" : "#version 420 core"));
                        assertTrue(source.contains("#define COMBATANT_GLASS_TEXT_NATIVE 1"));
                        assertFalse(source.contains("UIEffectState"));
                        compile(compiler, options, id, source, shaderc_fragment_shader, vulkan);
                        Identifier effect = CombatantShaderSources.surfaceEffectVariantId(id, CombatantShaderSources.SurfaceOutput.COLOR);
                        String effectSource = CombatantShaderSources.load(resources, effect);
                        assertTrue(effectSource.contains("layout(binding = 8) uniform sampler2D uEffectTable"));
                        assertTrue(effectSource.contains("layout(std140, binding = 9) uniform UIEffectState"));
                        assertTrue(effectSource.contains("combatantSurfaceBaseMain"));
                        compile(compiler, options, effect, effectSource, shaderc_fragment_shader, vulkan);
                        compileStorageResponse(resources, compiler, options, vulkan, id, CombatantShaderSources.SurfaceOutput.COLOR);
                    }
                }
            }
        } finally {
            if (options != 0L) shaderc_compile_options_release(options);
            if (compiler != 0L) shaderc_compiler_release(compiler);
        }
    }

    private static void compileResponses(ResourceManager resources, long compiler, long options, boolean vulkan,
                                         String[] families, CombatantShaderSources.SurfaceOutput output) {
        for (String family : families) {
            for (String transport : new String[]{"storage", "sampled"}) {
                Identifier base = Identifier.fromNamespaceAndPath("combatant", "shaders/ui/native/clip_" + family + "_" + transport + ".frag");
                String plain = CombatantShaderSources.load(resources, base);
                assertFalse(plain.contains("UIEffectState"));
                Identifier effect = CombatantShaderSources.surfaceEffectVariantId(base, output);
                String source = CombatantShaderSources.load(resources, effect);
                assertEquals(output.premultiplied(), source.contains("#define COMBATANT_SURFACE_EFFECT_PREMULTIPLIED 1"));
                assertTrue(source.contains("#define COMBATANT_CLIP_NATIVE_COORDS 1"));
                assertTrue(source.contains("layout(binding = 8) uniform sampler2D uEffectTable"));
                assertTrue(source.contains("layout(std140, binding = 9) uniform UIEffectState"));
                assertTrue(source.contains("combatantSurfaceBaseMain"));
                compile(compiler, options, effect, source, shaderc_fragment_shader, vulkan);
                compileStorageResponse(resources, compiler, options, vulkan, base, output);
            }
        }
    }

    private static void compileStorageResponse(ResourceManager resources, long compiler, long options, boolean vulkan,
                                               Identifier base, CombatantShaderSources.SurfaceOutput output) {
        Identifier id = CombatantShaderSources.nativeStorageSurfaceEffectVariantId(base, output);
        String source = CombatantShaderSources.load(resources, id);
        assertTrue(source.startsWith("#version 430 core"));
        assertEquals(output.premultiplied(), source.contains("#define COMBATANT_SURFACE_EFFECT_PREMULTIPLIED 1"));
        assertTrue(source.contains("#define COMBATANT_SURFACE_EFFECT_SSBO 1"));
        assertTrue(source.contains("#define COMBATANT_COVERAGE_TABLE_BINDING 8"));
        assertTrue(source.contains("layout(std430, binding = COMBATANT_COVERAGE_TABLE_BINDING)"));
        assertTrue(source.contains("layout(std140, binding = 9) uniform UIEffectState"));
        assertTrue(source.contains("combatantSurfaceBaseMain"));
        compile(compiler, options, id, source, shaderc_fragment_shader, vulkan);
    }

    private static void compile(long compiler, long options, Identifier id, String source, int kind, boolean vulkan) {
        assertFalse(source.contains("#include"), id.toString());
        if (vulkan) source = CombatantShaderSources.ensureVulkanMacro(source);
        ByteBuffer utf8 = MemoryUtil.memUTF8(source, false);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            long result = shaderc_compile_into_spv(compiler, utf8, kind,
                    stack.UTF8(id.toString()), stack.UTF8("main"), options);
            assertNotEquals(0L, result);
            try {
                assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                        id + " (vulkan=" + vulkan + "): " + shaderc_result_get_error_message(result));
            } finally {
                shaderc_result_release(result);
            }
        } finally {
            MemoryUtil.memFree(utf8);
        }
    }
}
