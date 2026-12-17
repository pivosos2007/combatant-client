/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.shader;

import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode;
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
import java.util.HashSet;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

final class UiGlassShaderCompileTest {
    @Test
    void standardColorBlendOpcodesMatchSharedShaderAndDoNotOverlapOpticalResponses() throws java.io.IOException {
        String shader = Files.readString(Path.of("src/main/resources/assets/combatant/shaders/ui/includes/ui_backdrop_blend.glsl"));
        var ids = new HashSet<Integer>();
        int standardCount = 0;
        for (var mode : UiBackdropBlendMode.values()) {
            assertTrue(ids.add(mode.shaderId()), mode.name());
            if (mode.isStandardColorBlend()) {
                standardCount++;
                String constant = "COMBATANT_BLEND_" + mode.name();
                assertTrue(shader.contains("const int " + constant + " = " + mode.shaderId() + ";"), mode.name());
                assertTrue(shader.contains("mode == " + constant), mode.name());
                assertTrue(mode.shaderId() < 6 || mode.shaderId() > 10, mode.name());
            } else {
                assertTrue(mode.shaderId() >= 6 && mode.shaderId() <= 10, mode.name());
            }
        }
        assertEquals(16, standardCount);
        assertEquals(5, ids.size() - standardCount);
        assertEquals(6, UiBackdropBlendMode.NEGATIVE.shaderId());
        assertEquals(10, UiBackdropBlendMode.SOLARIZE.shaderId());
    }

    @Test
    void compilesDefaultAndCustomVisualsWithEveryClipAndUnderlayVariant() {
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
        assertNotEquals(0L, compiler);
        assertNotEquals(0L, options);
        try {
            shaderc_compile_options_set_auto_bind_uniforms(options, true);
            shaderc_compile_options_set_auto_map_locations(options, true);
            for (boolean vulkan : new boolean[]{false, true}) {
                shaderc_compile_options_set_target_env(options,
                        vulkan ? shaderc_target_env_vulkan : shaderc_target_env_opengl,
                        vulkan ? shaderc_env_version_vulkan_1_2 : shaderc_env_version_opengl_4_5);
                for (String name : new String[]{"ui/glass/ui_liquid_glass_batch", "ui/glass/ui_glass_flow", "ui/glass/ui_glass_impact", "ui/glass/ui_glass_ripple", "ui/glass/ui_glass_ice_blend", "ui/glass/ui_glass_climate", "ui/glass/ui_glass_tooltip"}) {
                    for (int variant = 0; variant < 4; variant++) {
                        Identifier id = Identifier.fromNamespaceAndPath("combatant", "shaders/" + name + ".frag");
                        if ((variant & 1) != 0) id = CombatantShaderSources.analyticClipVariantId(id);
                        if ((variant & 2) != 0) id = CombatantShaderSources.uiUnderlayVariantId(id);
                        compile(resources, compiler, options, id, shaderc_fragment_shader, vulkan);
                    }
                }
                Identifier ordinaryVertex = Identifier.fromNamespaceAndPath("combatant",
                        "shaders/common/texture/pos_tex_local_color_rect_params9.vert");
                compile(resources, compiler, options, ordinaryVertex, shaderc_vertex_shader, vulkan);

                shaderc_compile_options_set_auto_bind_uniforms(options, false);
                shaderc_compile_options_set_auto_map_locations(options, false);
                try {
                    compile(resources, compiler, options, nativeId("clip_glass.vert"), shaderc_vertex_shader, vulkan);
                    for (String family : new String[]{"glass", "glass_flow", "glass_impact", "glass_ripple",
                            "glass_tooltip", "glass_ice_blend", "glass_climate"}) {
                        for (String underlay : new String[]{"", "_underlay"}) {
                            for (String transport : new String[]{"storage", "sampled"}) {
                                compile(resources, compiler, options,
                                        nativeId("clip_" + family + underlay + "_" + transport + ".frag"),
                                        shaderc_fragment_shader, vulkan);
                            }
                        }
                    }
                } finally {
                    shaderc_compile_options_set_auto_bind_uniforms(options, true);
                    shaderc_compile_options_set_auto_map_locations(options, true);
                }
            }
        } finally {
            shaderc_compile_options_release(options);
            shaderc_compiler_release(compiler);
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
        // Expanded glass shaders can exceed LWJGL's fixed-size thread-local stack.
        ByteBuffer sourceUtf8 = MemoryUtil.memUTF8(source, false);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            long result = shaderc_compile_into_spv(compiler, sourceUtf8, kind,
                    stack.UTF8(id.toString()), stack.UTF8("main"), options);
            assertNotEquals(0L, result);
            try {
                assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                        id + " (vulkan=" + vulkan + "): " + shaderc_result_get_error_message(result));
            } finally {
                shaderc_result_release(result);
            }
        } finally {
            MemoryUtil.memFree(sourceUtf8);
        }
    }
}
