/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.vulkan.util;

import combatant.client.util.logging.DebugLog;

/**
 * Vulkan render-pass and advanced-shader state shared by backend hooks.
 */
public enum VulkanRenderStateBridge {
    ;

    public enum StencilMode {
        DISABLED,
        WRITE,
        RESTORE,
        TEST
    }

    public static boolean forceDisableStencil() {
        return runtimeStencilDisabled;
    }

    public static String stencilDisableReason() {
        return runtimeStencilDisableReason;
    }

    public static void disableStencilAfterFailure(String reason, Throwable t) {
        runtimeStencilDisabled = true;
        runtimeStencilDisableReason = reason == null ? "runtime-failure" : reason;
        stencilMode = StencilMode.DISABLED;
        stencilReference = 0;
        stencilCompareReference = 0;
        stencilClearRequested = false;
        currentRenderPassStencilAttachment = false;
        String key = runtimeStencilDisableReason + "|" + (t == null ? "null" : t.getClass().getSimpleName());
        DebugLog.errorOnChange("shapeclip.vulkan.disabled.after.failure", key,
                "[ShapeClip/Vulkan] disabling stencil after failure: reason=%s error=%s: %s",
                runtimeStencilDisableReason,
                t == null ? "none" : t.getClass().getSimpleName(),
                t == null ? "" : t.getMessage());
    }

    private static volatile boolean vulkanBackendActive;
    private static volatile StencilMode stencilMode = StencilMode.DISABLED;
    private static volatile int stencilReference;
    private static volatile int stencilCompareReference;
    private static volatile boolean stencilClearRequested;
    private static volatile boolean currentRenderPassStencilAttachment;
    private static volatile boolean runtimeStencilDisabled;
    private static volatile String runtimeStencilDisableReason = "none";
    private static volatile boolean computeShadersSupported;
    private static volatile boolean tessellationShadersSupported;
    private static volatile boolean geometryShadersSupported;
    private static volatile boolean shaderStorageBuffersSupported;

    public static void setVulkanBackendActive(boolean active) {
        vulkanBackendActive = active;
        if (!active) {
            stencilMode = StencilMode.DISABLED;
            stencilReference = 0;
            stencilCompareReference = 0;
            stencilClearRequested = false;
            currentRenderPassStencilAttachment = false;
            runtimeStencilDisabled = false;
            runtimeStencilDisableReason = "none";
        }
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

    public static void setStencilMode(StencilMode mode, int reference, int compareReference) {
        if (forceDisableStencil()) {
            stencilMode = StencilMode.DISABLED;
            stencilReference = 0;
            stencilCompareReference = 0;
            stencilClearRequested = false;
            currentRenderPassStencilAttachment = false;
            return;
        }
        stencilMode = mode == null ? StencilMode.DISABLED : mode;
        stencilReference = clampStencilReference(reference);
        stencilCompareReference = clampStencilReference(compareReference);
    }

    public static void requestStencilClear() {
        if (forceDisableStencil()) return;
        stencilClearRequested = true;
    }

    public static boolean consumeStencilClearRequested() {
        if (forceDisableStencil()) {
            stencilClearRequested = false;
            return false;
        }
        boolean requested = stencilClearRequested;
        stencilClearRequested = false;
        return requested;
    }

    private static boolean stencilAttachmentRequiredForNextPass() {
        if (forceDisableStencil()) return false;
        return stencilMode != StencilMode.DISABLED || stencilClearRequested;
    }

    public static boolean currentRenderPassNeedsStencilAttachment() {
        return vulkanBackendActive && !forceDisableStencil() && currentRenderPassStencilAttachment;
    }

    public static void markCurrentRenderPassStencilAttachment(boolean attached) {
        currentRenderPassStencilAttachment = vulkanBackendActive && !forceDisableStencil() && attached;
    }

    public static boolean currentRenderPassHasStencilAttachment() {
        return vulkanBackendActive && !forceDisableStencil() && currentRenderPassStencilAttachment;
    }

    public static StencilMode stencilMode() {
        return stencilMode;
    }

    public static int stencilReference() {
        return stencilReference;
    }

    public static int stencilCompareReference() {
        return stencilCompareReference;
    }

    public static int dynamicStencilReference() {
        return stencilCompareReference;
    }

    private static int clampStencilReference(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
