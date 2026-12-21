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

final class ReimaginedSkyShaderCompileTest {
    @Test
    void compilesSkyAndCloudRayConsumersForOpenGlAndVulkan() {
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
                Identifier sky = Identifier.fromNamespaceAndPath("combatant", "shaders/world/environment/reimagined_skybox.frag");
                String skySource = CombatantShaderSources.load(resources, sky);
                for (String defines : new String[]{"", "#define COMBATANT_BLACK_HOLE\n",
                        "#define COMBATANT_BLACK_HOLE\n#define COMBATANT_BLACK_HOLE_SDR\n"}) {
                    compile(compiler, options, sky.toString(), skySource, shaderc_fragment_shader, defines);
                }
                for (String name : new String[]{"dream_cloud_density", "dream_cloud_integrate",
                        "dream_far_clouds", "dream_cloud_merge", "dream_cloud_temporal"}) {
                    Identifier id = Identifier.fromNamespaceAndPath("combatant", "world/environment/" + name + ".comp");
                    compile(compiler, options, name, CombatantShaderSources.loadNativeStage(resources, id, ".comp"),
                            shaderc_compute_shader, "");
                }
            }
        } finally {
            if (options != 0L) shaderc_compile_options_release(options);
            if (compiler != 0L) shaderc_compiler_release(compiler);
        }
    }

    private static void compile(long compiler, long options, String name, String source, int kind, String defines) {
        source = source.replaceFirst("#version \\d+ core", "#version 450 core\n" + defines);
        long result = shaderc_compile_into_spv(compiler, source, kind, name, "main", options);
        assertNotEquals(0L, result);
        try {
            assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                    name + " " + defines + ": " + shaderc_result_get_error_message(result));
        } finally {
            shaderc_result_release(result);
        }
    }
}
