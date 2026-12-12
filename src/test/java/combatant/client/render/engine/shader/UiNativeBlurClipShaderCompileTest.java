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

final class UiNativeBlurClipShaderCompileTest {
    @Test
    void compilesOrdinaryAndNativePreparedBlurStagesForBothBackends() {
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
                for (boolean corners : new boolean[]{false, true}) {
                    String family = corners ? "blur_corners" : "blur";
                    String ordinary = corners ? "ui_blur_batch_corners" : "ui_blur_batch";
                    Identifier vertex = id("common/geometry/pos_local_color_rect_params" + (corners ? "2" : "") + ".vert");
                    Identifier fragment = id("ui/blur/" + ordinary + ".frag");
                    compile(resources, compiler, options, vertex, shaderc_vertex_shader, vulkan);
                    compile(resources, compiler, options, fragment, shaderc_fragment_shader, vulkan);
                    compile(resources, compiler, options, CombatantShaderSources.analyticClipVariantId(fragment),
                            shaderc_fragment_shader, vulkan);
                    compile(resources, compiler, options, id("ui/native/clip_" + family + ".vert"),
                            shaderc_vertex_shader, vulkan);
                    for (String transport : new String[]{"storage", "sampled"}) {
                        Identifier nativeFragment = id("ui/native/clip_" + family + "_" + transport + ".frag");
                        String source = CombatantShaderSources.load(resources, nativeFragment);
                        assertTrue(source.contains("layout(binding = 1) uniform sampler2D u_Texture;"), nativeFragment.toString());
                        assertTrue(source.contains("combatantClipDistance(combatantLogicalFragCoord())"), nativeFragment.toString());
                        assertTrue(source.contains(corners ? "alpha * v_Color.a" : "smoothedAlpha * mask * v_Params.w"),
                                nativeFragment.toString());
                        compile(resources, compiler, options, nativeFragment, shaderc_fragment_shader, vulkan);
                    }
                }
            }
        } finally {
            if (options != 0L) shaderc_compile_options_release(options);
            if (compiler != 0L) shaderc_compiler_release(compiler);
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("combatant", "shaders/" + path);
    }

    private static void compile(ResourceManager resources, long compiler, long options, Identifier id,
                                int kind, boolean vulkan) {
        String source = CombatantShaderSources.load(resources, id);
        assertFalse(source.contains("#include"), id.toString());
        if (vulkan) {
            source = source.replaceFirst("#version (330|420|430) core", "#version 450 core");
            source = CombatantShaderSources.ensureVulkanMacro(source);
        }
        long result = shaderc_compile_into_spv(compiler, source, kind, id.toString(), "main", options);
        assertNotEquals(0L, result);
        try {
            assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                    id + " (vulkan=" + vulkan + "): " + shaderc_result_get_error_message(result));
        } finally {
            shaderc_result_release(result);
        }
    }
}
