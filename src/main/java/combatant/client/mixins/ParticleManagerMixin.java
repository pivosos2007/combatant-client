/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import combatant.client.render.engine.light.ParticleLightCache;
import combatant.client.render.engine.particle.ParticleExtractGate;
import combatant.client.util.player.effect.StatusEffectHeuristics;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.NoRender;
import combatant.client.util.particle.ParticleClassCatalog;

import java.util.Map;

@Mixin(ParticleEngine.class)
public class ParticleManagerMixin {
    @Shadow @Final private Map<?, ?> particles;

    @Inject(method = "extract", at = @At("HEAD"), cancellable = true)
    private void combatant$skipEmptyParticleExtraction(ParticlesRenderState state, Frustum frustum,
                                                       Camera camera, float partialTick, CallbackInfo ci) {
        if (!ParticleExtractGate.shouldExtract(particles)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "createParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)Lnet/minecraft/client/particle/Particle;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$particleCreate(
            ParticleOptions parameters,
            double x, double y, double z,
            double velocityX, double velocityY, double velocityZ,
            CallbackInfoReturnable<Particle> cir
    ) {
        StatusEffectHeuristics.handle(parameters, x, y, z);

        NoRender noRender = Modules.get(NoRender.class);
        if (noRender != null && noRender.offParticle(NoRender.OPTION_ALL_PARTICLES)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void combatant$particleAdd(Particle particle, CallbackInfo ci) {
        ParticleClassCatalog.observe(particle);
        NoRender noRender = Modules.get(NoRender.class);
        if (noRender != null && noRender.shouldHideParticle(particle)) {
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void combatant$clearParticleLightAtTickStart(CallbackInfo ci) {
        ParticleLightCache.shared().clear();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void combatant$clearParticleLightAtTickEnd(CallbackInfo ci) {
        ParticleLightCache.shared().clear();
    }

    @Inject(method = "clearParticles", at = @At("HEAD"))
    private void combatant$clearParticleLightWithParticles(CallbackInfo ci) {
        ParticleLightCache.shared().clear();
    }

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void combatant$clearParticleLightOnLevelChange(CallbackInfo ci) {
        ParticleLightCache.shared().clear();
    }
}



