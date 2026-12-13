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

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

final class UiCoverageFieldShaderCompileTest {
    @Test
    void compilesSharedFieldAndClipDecodersWithIndependentTransports() throws IOException {
        ResourceManager resources = (ResourceManager) Proxy.newProxyInstance(
                ResourceManager.class.getClassLoader(), new Class<?>[]{ResourceManager.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("getResource")) throw new UnsupportedOperationException(method.getName());
                    Identifier id = (Identifier) args[0];
                    Path path = Path.of("src/main/resources/assets", id.getNamespace(), id.getPath());
                    return Files.isRegularFile(path)
                            ? Optional.of(new Resource(null, () -> Files.newInputStream(path))) : Optional.empty();
                });
        Identifier id = Identifier.fromNamespaceAndPath("combatant", "shaders/ui/tests/coverage.frag");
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
                for (boolean clipStorage : new boolean[]{false, true}) {
                    for (boolean fieldStorage : new boolean[]{false, true}) {
                        boolean modern = vulkan || clipStorage || fieldStorage;
                        StringBuilder raw = new StringBuilder(modern ? "#version 450 core\n" : "#version 330 core\n");
                        if (vulkan) raw.append("#define COMBATANT_CLIP_NATIVE_COORDS 1\n");
                        if (modern) raw.append("#define COMBATANT_CLIP_READ_TABLE 1\n"
                                + "#define COMBATANT_READ_TABLE_BINDING 1\n#define COMBATANT_CLIP_RANGE_BINDING 2\n");
                        if (clipStorage) raw.append("#define COMBATANT_READ_TABLE_SSBO 1\n");
                        if (fieldStorage) raw.append("#define COMBATANT_COVERAGE_READ_STORAGE 1\n"
                                + "#define COMBATANT_COVERAGE_TABLE_BINDING 3\n");
                        else raw.append(modern ? "layout(binding=3) uniform sampler2D fieldData;\n"
                                : "uniform sampler2D fieldData;\n");
                        raw.append(modern ? "layout(std140,binding=0) " : "layout(std140) ");
                        raw.append("""
                                uniform UIBatch { vec4 uScreen; vec4 uLayer; };
                                #include <combatant:shaders/ui/includes/ui_clip.glsl>
                                #include <combatant:shaders/ui/includes/ui_coverage_table.glsl>
                                layout(location = 0) out vec4 color;
                                void main() {
                                    vec2 p = combatantLogicalFragCoord();
                                    float clip = combatantClipCoverage(combatantClipDistance(p), uScreen.zw / max(uScreen.xy, vec2(1.0)));
                                """);
                        raw.append(fieldStorage
                                ? "    float field = combatantCoverageProgram(0, 2, p);\n"
                                : "    float field = combatantCoverageProgram(fieldData, 0, 2, p);\n");
                        raw.append("    color = vec4(vec3(field), clip);\n}\n");
                        String source = CombatantShaderSources.expandIncludes(resources, id, raw.toString(), new HashSet<>());
                        assertFalse(source.contains("#include"));
                        long result = shaderc_compile_into_spv(compiler, source, shaderc_fragment_shader,
                                id.toString(), "main", options);
                        assertNotEquals(0L, result);
                        try {
                            assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                                    "vulkan=" + vulkan + ", clipStorage=" + clipStorage + ", fieldStorage=" + fieldStorage
                                            + ": " + shaderc_result_get_error_message(result));
                        } finally {
                            shaderc_result_release(result);
                        }
                    }
                }
            }
        } finally {
            shaderc_compile_options_release(options);
            shaderc_compiler_release(compiler);
        }
    }
}
