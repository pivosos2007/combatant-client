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
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

final class WorldGlassShaderCompileTest {
    @Test
    void compilesWorldMaskAndCompositeVariants() throws Exception {
        Path root = Path.of("src/main/resources/assets/combatant/shaders/world/effects");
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
                for (String file : new String[]{"world_post_reflection_mask.frag", "world_post_reflection_mask_sampled_depth.frag"}) {
                    compile(compiler, options, root.resolve(file), vulkan, "#define COMBATANT_DATA_OUTPUT\n");
                }
                for (boolean reflection : new boolean[]{false, true}) {
                    for (boolean hdr : new boolean[]{false, true}) {
                        String defines = (reflection ? "#define COMBATANT_WORLD_REFLECTION\n" : "")
                                + (hdr ? "#define COMBATANT_SCENE_LINEAR_COLOR\n" : "");
                        compile(compiler, options, root.resolve("world_mask_distortion.frag"), vulkan, defines);
                    }
                }
            }
        } finally {
            if (options != 0L) shaderc_compile_options_release(options);
            if (compiler != 0L) shaderc_compiler_release(compiler);
        }
    }

    private static void compile(long compiler, long options, Path file, boolean vulkan, String defines) throws Exception {
        String source = Files.readString(file).replace("#version 330 core",
                (vulkan ? "#version 450 core\n" : "#version 330 core\n") + defines);
        long result = shaderc_compile_into_spv(compiler, source, shaderc_fragment_shader, file.toString(), "main", options);
        assertNotEquals(0L, result);
        try {
            assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                    file + " (vulkan=" + vulkan + ", defines=" + defines + "): " + shaderc_result_get_error_message(result));
        } finally {
            shaderc_result_release(result);
        }
    }
}
