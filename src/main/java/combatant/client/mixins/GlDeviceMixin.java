/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.backend.opengl.DirectStateAccess;
import com.mojang.renderpearl.backend.opengl.FrameBufferCache;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL32C;
import combatant.client.render.engine.rhi.backend.gl.GlNativeStateTracker;
import combatant.client.render.engine.rhi.backend.gl.GlCapabilityLevel;
import combatant.client.render.engine.rhi.backend.gl.GlShaderProgramCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.gen.Invoker;
import combatant.client.mixininterface.IGlBackendInfo;

import java.nio.ByteBuffer;

@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlDevice")
public abstract class GlDeviceMixin implements IGlBackendInfo {
    @Shadow
    public abstract DeviceInfo getDeviceInfo();

    @Override
    @Invoker("directStateAccess")
    public abstract DirectStateAccess combatant$directStateAccess();

    @Override
    @Invoker("frameBufferCache")
    public abstract FrameBufferCache combatant$frameBufferCache();

    @Override
    @Invoker("stateManager")
    public abstract GlStateManager combatant$stateManager();

    @Override
    public boolean combatant$nativeDirectStateAccess() {
        // USE_GL_* flags only permit a feature; this set records Mojang's resolved selection.
        return getDeviceInfo().underlyingExtensions().contains("GL_ARB_direct_state_access");
    }

    @Override
    public boolean combatant$khrDebug() {
        return getDeviceInfo().underlyingExtensions().contains("GL_KHR_debug");
    }

    @WrapOperation(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/lwjgl/opengl/GL;createCapabilities()Lorg/lwjgl/opengl/GLCapabilities;"
            )
    )
    private GLCapabilities combatant$captureMojangGlCapabilities(Operation<GLCapabilities> original) {
        GLCapabilities caps = original.call();
        GlNativeStateTracker.resetBlaze3dProgram();
        combatant$computeShaders = caps.OpenGL43 || caps.GL_ARB_compute_shader;
        combatant$tessellationShaders = caps.OpenGL40 || caps.GL_ARB_tessellation_shader;
        combatant$geometryShaders = caps.OpenGL32 || caps.GL_ARB_geometry_shader4;
        combatant$shaderStorageBuffers = (caps.OpenGL43 || caps.GL_ARB_shader_storage_buffer_object)
                && caps.glMemoryBarrier != 0L;
        combatant$imageLoadStore = caps.OpenGL42 || caps.GL_ARB_shader_image_load_store;
        combatant$multiBind = caps.OpenGL44 || caps.GL_ARB_multi_bind;
        combatant$copyImage = caps.OpenGL43 || caps.GL_ARB_copy_image;
        combatant$attachmentInvalidation = caps.OpenGL43 || caps.GL_ARB_invalidate_subdata;
        combatant$vendor = combatant$glString(GL11C.GL_VENDOR);
        combatant$renderer = combatant$glString(GL11C.GL_RENDERER);
        // Query the current context exactly once, on the thread that created Mojang's GL capabilities.
        // This may differ from the minimum OpenGL version requested by the game.
        combatant$glVersion = combatant$glString(GL11C.GL_VERSION);
        combatant$glslVersion = combatant$glString(GL20C.GL_SHADING_LANGUAGE_VERSION);
        combatant$glProfile = combatant$readContextProfile();
        combatant$availableCapabilitiesLevel = GlCapabilityLevel.describe(caps);
        GlShaderProgramCache.invalidateFingerprint();
        return caps;
    }

    @Override
    public boolean combatant$computeShaders() { return combatant$computeShaders; }

    @Override
    public boolean combatant$tessellationShaders() { return combatant$tessellationShaders; }

    @Override
    public boolean combatant$geometryShaders() { return combatant$geometryShaders; }

    @Override
    public boolean combatant$shaderStorageBuffers() { return combatant$shaderStorageBuffers; }

    @Override
    public boolean combatant$imageLoadStore() { return combatant$imageLoadStore; }

    @Override
    public boolean combatant$multiBind() { return combatant$multiBind; }

    @Override
    public boolean combatant$copyImage() { return combatant$copyImage; }

    @Override
    public boolean combatant$attachmentInvalidation() { return combatant$attachmentInvalidation; }
    @Override
    public String combatant$vendor() { return combatant$vendor; }

    @Override
    public String combatant$renderer() { return combatant$renderer; }

    @Override
    public String combatant$glVersion() { return combatant$glVersion; }

    @Override
    public String combatant$glslVersion() { return combatant$glslVersion; }

    @Override
    public String combatant$glProfile() { return combatant$glProfile; }

    @Override
    public String combatant$availableCapabilitiesLevel() { return combatant$availableCapabilitiesLevel; }

    @Unique
    private static String combatant$readContextProfile() {
        try {
            int mask = GL11C.glGetInteger(GL32C.GL_CONTEXT_PROFILE_MASK);
            if ((mask & GL32C.GL_CONTEXT_CORE_PROFILE_BIT) != 0) return "Core";
            if ((mask & GL32C.GL_CONTEXT_COMPATIBILITY_PROFILE_BIT) != 0) return "Compatibility";
        } catch (Throwable ignored) {
            // Profile is informational; version and capabilities remain authoritative.
        }
        return "unknown";
    }

    @Unique
    private static String combatant$glString(int name) {
        try {
            String value = GL11C.glGetString(name);
            return value == null ? "" : value;
        } catch (Throwable ignored) {
            return "";
        }
    }

    // RenderPearl 26.3 also passes width>>mip and height>>mip directly to glTexImage2D.
    // Clamping only BaseGpuTexture accessors would leave actual GL storage incomplete.
    // Wrap both allocation sites (2D and cubemap) before the native allocation, preserving
    // texture identity, format, binding state, level count and Mojang's error handling.
    @WrapOperation(method = "createTexture(Ljava/lang/String;ILcom/mojang/renderpearl/api/GpuFormat;IIII)Lcom/mojang/renderpearl/api/textures/GpuTexture;",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL33C;glTexImage2D(IIIIIIIILjava/nio/ByteBuffer;)V"),
            require = 2, allow = 2)
    private void combatant$fixRectangularMipAllocation(int target, int level, int internalFormat,
                                                        int width, int height, int border, int format,
                                                        int type, ByteBuffer pixels, Operation<Void> original) {
        original.call(target, level, internalFormat, level > 0 && width == 0 ? 1 : width, level > 0 && height == 0 ? 1 : height,
                border, format, type, pixels);
    }

    @Unique private boolean combatant$computeShaders;
    @Unique private boolean combatant$tessellationShaders;
    @Unique private boolean combatant$geometryShaders;
    @Unique private boolean combatant$shaderStorageBuffers;
    @Unique private boolean combatant$imageLoadStore;
    @Unique private boolean combatant$multiBind;
    @Unique private boolean combatant$copyImage;
    @Unique private boolean combatant$attachmentInvalidation;
    @Unique private String combatant$vendor = "";
    @Unique private String combatant$renderer = "";
    @Unique private String combatant$glVersion = "";
    @Unique private String combatant$glslVersion = "";
    @Unique private String combatant$glProfile = "unknown";
    @Unique private String combatant$availableCapabilitiesLevel = "";

}
