/* Copyright (c) 2026 pivosos2007. GPL-3.0-only. */
package combatant.client.render.engine.shader;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.util.shaderc.Shaderc.*;

final class SodiumBlockLayerShaderCompileTest {
    private static final Pattern INCLUDE = Pattern.compile("(?m)^\\s*#include <([^:>]+):([^>]+)>");

    @Test
    void compilesForwardTerrainForBothBackends() throws Exception {
        String rawVsh = Files.readString(Path.of(
                "src/main/resources/assets/combatant/shaders/sodium/block_layer_opaque.vsh"));
        assertTrue(rawVsh.contains("(_vert_position + translation) - u_CameraOffset"),
                "block_layer_opaque.vsh must subtract u_CameraOffset for Sodium 0.9.4 camera-relative coordinates");
        assertFalse(rawVsh.contains("USE_FOG"),
                "block_layer_opaque.vsh must not gate fog/fade on removed Sodium USE_FOG macro");
        assertFalse(rawVsh.contains("COMBATANT_DEFERRED_GBUFFER"),
                "the removed experimental deferred pipeline must not keep G-buffer shader branches");

        long compiler = shaderc_compiler_initialize();
        long options = shaderc_compile_options_initialize();
        assertNotEquals(0L, compiler);
        assertNotEquals(0L, options);
        try {
            shaderc_compile_options_set_auto_bind_uniforms(options, true);
            for (boolean vulkan : new boolean[] {false, true}) {
                // Legacy GL has standalone uniforms; RenderPearl's SPIR-V path requires explicit stage locations.
                shaderc_compile_options_set_auto_map_locations(options, !vulkan);
                shaderc_compile_options_set_target_env(options,
                        vulkan ? shaderc_target_env_vulkan : shaderc_target_env_opengl,
                        vulkan ? shaderc_env_version_vulkan_1_2 : shaderc_env_version_opengl_4_5);
                for (boolean sphericalFog : new boolean[] {false, true}) {
                    for (boolean cutout : new boolean[] {false, true}) {
                        for (String extension : new String[] {"vsh", "fsh"}) {
                            String source = expand(Files.readString(Path.of(
                                    "src/main/resources/assets/combatant/shaders/sodium/block_layer_opaque." + extension)));
                            source = source.replace("#version 330 core", "#version 460 core");
                            int headerEnd = source.indexOf('\n') + 1;
                            String defines = "#define USE_VERTEX_COMPRESSION\n";
                            if (sphericalFog) defines += "#define USE_SPHERICAL_FOG\n";
                            if (cutout) defines += "#define ALPHA_CUTOUT 0.1\n";
                            source = source.substring(0, headerEnd) + defines + source.substring(headerEnd);
                            String label = extension + ": vulkan=" + vulkan + ", sphericalFog=" + sphericalFog
                                    + ", cutout=" + cutout;
                            long result = shaderc_compile_into_spv(compiler, source,
                                    extension.equals("vsh") ? shaderc_vertex_shader : shaderc_fragment_shader,
                                    label, "main", options);
                            assertNotEquals(0L, result);
                            try {
                                assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                                        label + ": " + shaderc_result_get_error_message(result));
                            } finally {
                                shaderc_result_release(result);
                            }
                        }
                    }
                }
            }
        } finally {
            shaderc_compile_options_release(options);
            shaderc_compiler_release(compiler);
        }
    }

    private static String expand(String source) {
        Matcher matcher = INCLUDE.matcher(source);
        StringBuilder expanded = new StringBuilder();
        while (matcher.find()) {
            String include = matcher.group(2);
            String resource = "assets/" + matcher.group(1) + "/"
                    + (include.startsWith("shaders/") ? include : "shaders/include/" + include);
            try (var stream = SodiumBlockLayerShaderCompileTest.class.getClassLoader().getResourceAsStream(resource)) {
                assertNotNull(stream, resource);
                matcher.appendReplacement(expanded, Matcher.quoteReplacement(
                        expand(new String(stream.readAllBytes(), StandardCharsets.UTF_8))));
            } catch (java.io.IOException failure) {
                throw new AssertionError("Unable to expand shader include " + resource, failure);
            }
        }
        matcher.appendTail(expanded);
        return expanded.toString();
    }
}
