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

final class UiSurfaceEffectShaderCompileTest {
    private static final String[] FRAGMENTS = {
            "ui/text/text.frag",
            "ui/text/text_mask.frag",
            "ui/text/text_msdf.frag",
            "ui/text/text_msdf_glass.frag",
            "ui/text/text_msdf_glass_blend.frag",
            "ui/geometry/rounded_rect_batch.frag",
            "common/geometry/pos_color.frag"
    };

    @Test
    void compilesSurfaceResponseWithAndWithoutClipForBothBackends() {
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
                        assertFalse(CombatantShaderSources.load(resources, id).contains("UIEffectState"));
                        id = CombatantShaderSources.surfaceEffectVariantId(id,
                                fragment.startsWith("ui/geometry/")
                                        ? CombatantShaderSources.SurfaceOutput.FRAG_COLOR
                                        : CombatantShaderSources.SurfaceOutput.COLOR);
                        String source = CombatantShaderSources.load(resources, id);
                        assertTrue(source.contains("combatantSurfaceBaseMain"));
                        assertTrue(source.contains("UIEffectState"));
                        assertFalse(source.contains("#include"), id.toString());
                        if (vulkan) source = source.replace("#version 330 core", "#version 450 core");
                        long result = shaderc_compile_into_spv(compiler, source, shaderc_fragment_shader,
                                id.toString(), "main", options);
                        assertNotEquals(0L, result);
                        try {
                            assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                                    id + " (vulkan=" + vulkan + "): " + shaderc_result_get_error_message(result));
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
