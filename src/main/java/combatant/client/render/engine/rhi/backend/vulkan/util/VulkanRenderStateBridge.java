/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.vulkan.util;

/**
 * Vulkan render-pass and advanced-shader state shared by backend hooks.
 */
public enum VulkanRenderStateBridge {
    ;

    private static volatile boolean vulkanBackendActive;
    private static volatile boolean computeShadersSupported;
    private static volatile boolean tessellationShadersSupported;
    private static volatile boolean geometryShadersSupported;
    private static volatile boolean shaderStorageBuffersSupported;

    public static void setVulkanBackendActive(boolean active) {
        vulkanBackendActive = active;
    }

    public static boolean vulkanBackendActive() {
        return vulkanBackendActive;
    }

    public static void configureAdvancedShaderCapabilities(boolean compute,
                                                           boolean tessellation,
                                                           boolean geometry,
                                                           boolean storageBuffers) {
        computeShadersSupported = compute;
        tessellationShadersSupported = tessellation;
        geometryShadersSupported = geometry;
        shaderStorageBuffersSupported = storageBuffers;
    }

    public static boolean computeShadersSupported() {
        return computeShadersSupported;
    }

    public static boolean tessellationShadersSupported() {
        return tessellationShadersSupported;
    }

    public static boolean geometryShadersSupported() {
        return geometryShadersSupported;
    }

    public static boolean shaderStorageBuffersSupported() {
        return shaderStorageBuffersSupported;
    }
}
