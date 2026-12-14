/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.postprocess.impl;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.shader.CombatantShaderSources;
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

final class TemporalMotionBlurFormatTest {
    @Test
    void storageAdmissionAndShaderSelectionAgree() {
        assertTrue(TemporalMotionBlurBackend.supportsStorageFormat(GpuFormat.RGBA8_UNORM));
        assertTrue(TemporalMotionBlurBackend.supportsStorageFormat(GpuFormat.RGBA16_FLOAT));
        assertFalse(TemporalMotionBlurBackend.supportsStorageFormat(GpuFormat.RG16_FLOAT));
        assertFalse(TemporalMotionBlurBackend.supportsStorageFormat(null));
        assertEquals("temporal/motion_blur", TemporalMotionBlurBackend.blurShader(GpuFormat.RGBA8_UNORM).getPath());
        assertEquals("temporal/motion_blur_hdr", TemporalMotionBlurBackend.blurShader(GpuFormat.RGBA16_FLOAT).getPath());
        assertThrows(IllegalArgumentException.class, () -> TemporalMotionBlurBackend.blurShader(GpuFormat.RG16_FLOAT));
    }

    @Test
    void bothOutputFormatsAndVelocityCompileForGlAndVulkan() {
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
            String sdr = CombatantShaderSources.loadNativeStage(resources,
                    TemporalMotionBlurBackend.blurShader(GpuFormat.RGBA8_UNORM), ".comp");
            String hdr = CombatantShaderSources.loadNativeStage(resources,
                    TemporalMotionBlurBackend.blurShader(GpuFormat.RGBA16_FLOAT), ".comp");
            assertTrue(sdr.contains("layout(binding = 5, rgba8)"));
            assertTrue(hdr.contains("layout(binding = 5, rgba16f)"));
            assertEquals(sdr.replace("binding = 5, rgba8", "binding = 5, rgba16f"), hdr);
            assertFalse(hdr.contains("#include"));
            String velocity = CombatantShaderSources.loadNativeStage(resources,
                    Identifier.fromNamespaceAndPath("combatant", "temporal/velocity_camera"), ".comp");
            assertTrue(velocity.contains("currentInverseView * vec4(currentViewPosition, 1.0)"));
            assertFalse(velocity.contains("currentInverseView * vec4(currentViewPosition, 0.0)"));
            for (boolean vulkan : new boolean[]{false, true}) {
                shaderc_compile_options_set_target_env(options,
                        vulkan ? shaderc_target_env_vulkan : shaderc_target_env_opengl,
                        vulkan ? shaderc_env_version_vulkan_1_2 : shaderc_env_version_opengl_4_5);
                for (String source : new String[]{sdr, hdr, velocity}) {
                    String prepared = vulkan ? source.replaceFirst("#version 430 core", "#version 450 core") : source;
                    long result = shaderc_compile_into_spv(compiler, prepared, shaderc_compute_shader,
                            "temporal/motion_blur", "main", options);
                    assertNotEquals(0L, result);
                    try {
                        assertEquals(shaderc_compilation_status_success, shaderc_result_get_compilation_status(result),
                                shaderc_result_get_error_message(result));
                    } finally {
                        shaderc_result_release(result);
                    }
                }
            }
        } finally {
            if (options != 0L) shaderc_compile_options_release(options);
            if (compiler != 0L) shaderc_compiler_release(compiler);
        }
    }
}
