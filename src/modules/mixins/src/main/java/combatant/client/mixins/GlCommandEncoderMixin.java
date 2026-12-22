/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.backend.opengl.GlRenderPipeline;
import combatant.client.render.engine.rhi.backend.gl.GlNativeStateTracker;
import com.mojang.renderpearl.backend.opengl.DirectStateAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * GlCommandEncoder is package-private in Mojang's OpenGL backend, so this mixin
 * targets it by binary name instead of importing the class.
 */
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlCommandEncoder")
public abstract class GlCommandEncoderMixin {
    @Shadow
    private GlRenderPipeline lastPipeline;
    @Unique private long combatant$nativeGraphicsRevision;

    /**
     * RenderPearl skips reapplying pipeline state when its cached pipeline identity is unchanged.
     * A native GL state change can invalidate depth-test/depth-write setup behind that cache, so
     * invalidate the cached pipeline identity whenever external native graphics work is observed.
     */
    @Inject(method = "setupDraw", at = @At("HEAD"))
    private void combatant$invalidatePipelineAfterNativeStateChange(CallbackInfo ci) {
        long revision = GlNativeStateTracker.nativeGraphicsRevision();
        if (combatant$nativeGraphicsRevision != revision) {
            combatant$nativeGraphicsRevision = revision;
            lastPipeline = null;
        }
    }

    @WrapOperation(
            method = "setupDraw",
            at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/opengl/GlRenderPipeline;bind()V")
    )
    private void combatant$trackNativeProgram(GlRenderPipeline pipeline, Operation<Void> original) {
        original.call(pipeline);
        GlNativeStateTracker.recordBlaze3dProgram(pipeline.program().getProgramId());
    }

    /**
     * Blaze3D exposes copyTextureToTexture in origin + extent form, while the OpenGL blit call
     * consumes origin + absolute end coordinates. Convert the extents at the backend boundary so
     * offset copies (for example atlas tiles) retain their requested size.
     */
    @WrapOperation(
            method = "copyTextureToTexture",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/backend/opengl/DirectStateAccess;blitFrameBuffers(IIIIIIIIIIII)V"
            )
    )
    private void combatant$fixTextureCopyRectangles(
            DirectStateAccess access,
            int readFramebuffer,
            int drawFramebuffer,
            int sourceX,
            int sourceY,
            int sourceWidth,
            int sourceHeight,
            int targetX,
            int targetY,
            int targetWidth,
            int targetHeight,
            int mask,
            int filter,
            Operation<Void> original
    ) {
        original.call(
                access,
                readFramebuffer,
                drawFramebuffer,
                sourceX,
                sourceY,
                sourceX + sourceWidth,
                sourceY + sourceHeight,
                targetX,
                targetY,
                targetX + targetWidth,
                targetY + targetHeight,
                mask,
                filter
        );
    }
}
