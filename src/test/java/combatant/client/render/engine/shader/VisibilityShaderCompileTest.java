/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.shader;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.lwjgl.util.shaderc.Shaderc.*;

final class VisibilityShaderCompileTest {
    @Test
    void compilesSharedHiZAndRainCompactionForOpenGlAndVulkan() throws Exception {
        Path root = Path.of("src/main/resources/assets/combatant/shaders");
        String[] shaders = {
                "visibility/hiz_base.comp",
                "visibility/hiz_reduce.comp",
                "world/environment/rain_compact.comp"
        };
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
                for (String name : shaders) {
                    String source = Files.readString(root.resolve(name));
                    assertFalse(source.contains("#include"), name + " must be self-contained");
                    String variant = vulkan
                            ? CombatantShaderSources.ensureVulkanMacro(
                                    source.replace("#version 430 core", "#version 450 core"))
                            : source;
                    long result = shaderc_compile_into_spv(compiler, variant,
                            shaderc_glsl_compute_shader, name, "main", options);
                    assertNotEquals(0L, result);
                    try {
                        assertEquals(shaderc_compilation_status_success,
                                shaderc_result_get_compilation_status(result),
                                name + " (vulkan=" + vulkan + "): " + shaderc_result_get_error_message(result));
                    } finally {
                        shaderc_result_release(result);
                    }
                }
            }
        } finally {
            shaderc_release_or_skip(options, compiler);
        }
    }

    private static void shaderc_release_or_skip(long options, long compiler) {
        if (options != 0L) shaderc_compile_options_release(options);
        if (compiler != 0L) shaderc_compiler_release(compiler);
    }
}
