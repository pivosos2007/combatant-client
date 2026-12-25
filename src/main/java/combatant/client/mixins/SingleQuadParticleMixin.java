/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.render.engine.particle.ParticleExtractScratch;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SingleQuadParticle.class)
public abstract class SingleQuadParticleMixin {
    @Shadow protected float roll;
    @Shadow protected float oRoll;

    @Shadow
    protected abstract void extractRotatedQuad(QuadParticleRenderState state, Camera camera,
                                                Quaternionf rotation, float tickDelta);

    @Inject(method = "extract", at = @At("HEAD"), cancellable = true)
    private void combatant$extractWithReusedRotation(QuadParticleRenderState state,
                                                     Camera camera, float tickDelta,
                                                     CallbackInfo ci) {
        Quaternionf rotation = ParticleExtractScratch.rotation();
        ((SingleQuadParticle) (Object) this).getFacingCameraMode().setRotation(rotation, camera, tickDelta);
        if (this.roll != 0.0f) {
            rotation.rotateZ(Mth.lerp(tickDelta, this.oRoll, this.roll));
        }
        this.extractRotatedQuad(state, camera, rotation, tickDelta);
        ci.cancel();
    }
}
