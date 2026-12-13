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

final class UiNativeMaterialPrimitiveClipShaderCompileTest {
    @Test
    void compilesOrdinaryAndNativeMaterialStagesForBothBackends() {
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
                compile(resources, compiler, options, id("materials/ui_material_primitive_textured_fast.vert"),
                        shaderc_vertex_shader, vulkan);
                for (String fragment : new String[]{"ui_material_primitive_batch.frag",
                        "ui_material_textured_primitive_batch.frag", "ui_material_scene_primitive_batch.frag",
                        "ui_material_scene_textured_primitive_batch.frag", "ui_material_climate_batch.frag"}) {
                    Identifier ordinary = id("materials/" + fragment);
                    compile(resources, compiler, options, ordinary, shaderc_fragment_shader, vulkan);
                    compile(resources, compiler, options, CombatantShaderSources.analyticClipVariantId(ordinary),
                            shaderc_fragment_shader, vulkan);
                }
                compile(resources, compiler, options, id("native/clip_material_primitive.vert"), shaderc_vertex_shader, vulkan);
                compile(resources, compiler, options, id("native/clip_material_primitive_storage.frag"), shaderc_fragment_shader, vulkan);
                compile(resources, compiler, options, id("native/clip_material_primitive_sampled.frag"), shaderc_fragment_shader, vulkan);
                compile(resources, compiler, options, id("native/clip_material_textured_primitive_storage.frag"), shaderc_fragment_shader, vulkan);
                compile(resources, compiler, options, id("native/clip_material_textured_primitive_sampled.frag"), shaderc_fragment_shader, vulkan);
                for (String material : new String[]{"material_scene_primitive", "material_scene_textured_primitive"}) {
                    for (String transport : new String[]{"storage", "sampled"}) {
                        compile(resources, compiler, options, id("native/clip_" + material + "_" + transport + ".frag"),
                                shaderc_fragment_shader, vulkan);
                    }
                }
                compile(resources, compiler, options, id("native/clip_climate_primitive_storage.frag"), shaderc_fragment_shader, vulkan);
                compile(resources, compiler, options, id("native/clip_climate_primitive_sampled.frag"), shaderc_fragment_shader, vulkan);
            }
        } finally {
            if (options != 0L) shaderc_compile_options_release(options);
            if (compiler != 0L) shaderc_compiler_release(compiler);
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("combatant", "shaders/ui/" + path);
    }

    private static void compile(ResourceManager resources, long compiler, long options, Identifier id,
                                int kind, boolean vulkan) {
        String source = CombatantShaderSources.load(resources, id);
        assertFalse(source.contains("#include"), id.toString());
        if (kind == shaderc_fragment_shader && (CombatantShaderSources.isAnalyticClipVariant(id)
                || id.getPath().contains("/native/"))) {
            assertTrue(source.contains("alpha *= clipAlpha;"), id.toString());
        }
        if (id.getPath().contains("/native/clip_material_scene_")) {
            assertTrue(source.contains("#define COMBATANT_SCENE_LIT_MATERIAL 1"), id.toString());
            assertTrue(source.contains("layout(binding = 7) uniform sampler2D u_SceneLight;"), id.toString());
        }
        if (id.getPath().contains("/native/clip_material_textured_primitive_")
                || id.getPath().contains("/native/clip_material_scene_textured_primitive_")) {
            assertTrue(source.contains("#define COMBATANT_MATERIAL_MICROTEXTURE 1"), id.toString());
            assertTrue(source.contains("layout(binding = 5) uniform sampler2D u_MaterialMicro;"), id.toString());
            assertTrue(source.contains("layout(binding = 6) uniform sampler2D u_MaterialColor;"), id.toString());
        }
        if (id.getPath().contains("/native/clip_climate_primitive_")) {
            assertTrue(source.contains("#define COMBATANT_CLIMATE_FIELD 1"), id.toString());
            assertTrue(source.contains("#define COMBATANT_CLIMATE_FIELD_BINDING 5"), id.toString());
            assertTrue(source.contains("#define COMBATANT_CLIMATE_BACKDROP_BINDING 6"), id.toString());
            assertTrue(source.contains("layout(binding = COMBATANT_CLIMATE_FIELD_BINDING) uniform sampler2D u_ClimateField;"), id.toString());
            assertTrue(source.contains("layout(binding = COMBATANT_CLIMATE_BACKDROP_BINDING) uniform sampler2D u_ClimateBackdrop;"), id.toString());
        }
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
