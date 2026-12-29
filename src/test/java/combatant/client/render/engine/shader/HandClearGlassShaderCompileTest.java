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

final class HandClearGlassShaderCompileTest {
    @Test
    void compilesHandProjectionVariants() throws Exception {
        Path root = Path.of("src/main/resources/assets/combatant/shaders");
        String[] shaders = {"hand_clear_glass.frag", "hand_projection_bounds.frag",
                "hand_projection_filter.frag", "hand_projection_outline.frag", "hand_projection_hologram.frag",
                "hand_projection_flame_history.frag", "hand_projection_flame_composite.frag",
                "hand_plasma.frag"};
        long compiler = shaderc_compiler_initialize();
        long options = shaderc_compile_options_initialize();
        try {
            assertNotEquals(0L, compiler);
            assertNotEquals(0L, options);
            shaderc_compile_options_set_auto_bind_uniforms(options, true);
            shaderc_compile_options_set_auto_map_locations(options, true);
            for (String shader : shaders) {
                String source = Files.readString(root.resolve("entity/hand/" + shader))
                        .replace("#include <combatant:shaders/entity/hand/includes/hand_palette.glsl>",
                                Files.readString(root.resolve("entity/hand/includes/hand_palette.glsl")))
                        .replace("#include <combatant:shaders/entity/hand/includes/hand_projection_bounds.glsl>",
                                Files.readString(root.resolve("entity/hand/includes/hand_projection_bounds.glsl")))
                        .replace("#include <combatant:shaders/entity/hand/includes/hand_edge_coverage.glsl>",
                                Files.readString(root.resolve("entity/hand/includes/hand_edge_coverage.glsl")))
                        .replace("#include <combatant:shared/scene_color.glsl>",
                                Files.readString(root.resolve("include/shared/scene_color.glsl")));
                assertFalse(source.contains("#include"));
                for (boolean vulkan : new boolean[]{false, true}) {
                    shaderc_compile_options_set_target_env(options,
                            vulkan ? shaderc_target_env_vulkan : shaderc_target_env_opengl,
                            vulkan ? shaderc_env_version_vulkan_1_2 : shaderc_env_version_opengl_4_5);
                    for (boolean hdr : new boolean[]{false, true}) {
                        String variant = source.replace("#version 330 core",
                                (vulkan ? "#version 450 core\n" : "#version 330 core\n")
                                        + (hdr ? "#define COMBATANT_SCENE_LINEAR_COLOR\n" : ""));
                        long result = shaderc_compile_into_spv(compiler, variant, shaderc_fragment_shader,
                                shader, "main", options);
                        assertNotEquals(0L, result);
                        try {
                            assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                                    shader + ", vulkan=" + vulkan + ", hdr=" + hdr + ": " + shaderc_result_get_error_message(result));
                        } finally {
                            shaderc_result_release(result);
                        }
                    }
                }
            }
        } finally {
            if (options != 0L) shaderc_compile_options_release(options);
            if (compiler != 0L) shaderc_compiler_release(compiler);
        }
    }
}
