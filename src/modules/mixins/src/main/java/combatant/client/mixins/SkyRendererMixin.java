/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.RenderPass;
import org.joml.Vector3fc;
import org.joml.Vector4fc;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.world.level.MoonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.NoRender;
import combatant.client.render.sky.SkyRenderPolicy;

@Mixin(SkyRenderer.class)
public abstract class SkyRendererMixin {
    @Unique
    private static boolean combatant$noRenderOff(combatant.client.config.values.BooleanGroupValue.Member option) {
        NoRender noRender = Modules.get(NoRender.class);
        return noRender != null && noRender.offWorld(option);
    }

    @Inject(method = "renderSkyDisc", at = @At("HEAD"), cancellable = true)
    private void combatant$noRenderSkyDisc(RenderPass pass, Vector3fc color, CallbackInfo ci) {
        if (combatant$noRenderOff(NoRender.OPTION_SKY)) ci.cancel();
    }

    @Inject(method = "renderEndSky", at = @At("HEAD"), cancellable = true)
    private void combatant$noRenderEndSky(RenderPass pass, CallbackInfo ci) {
        if (combatant$noRenderOff(NoRender.OPTION_SKY)) ci.cancel();
    }

    @Inject(method = "renderSun", at = @At("HEAD"), cancellable = true)
    private void combatant$noRenderSun(RenderPass pass, float alpha, PoseStack poseStack, CallbackInfo ci) {
        if (combatant$noRenderOff(NoRender.OPTION_SUN)) ci.cancel();
    }

    @Inject(method = "renderMoon", at = @At("HEAD"), cancellable = true)
    private void combatant$noRenderMoon(RenderPass pass, MoonPhase moonPhase, float alpha, PoseStack poseStack, CallbackInfo ci) {
        if (combatant$noRenderOff(NoRender.OPTION_MOON)) ci.cancel();
    }

    @Inject(method = "renderStars", at = @At("HEAD"), cancellable = true)
    private void combatant$noRenderStars(RenderPass pass, float alpha, PoseStack poseStack, CallbackInfo ci) {
        if (combatant$noRenderOff(NoRender.OPTION_STARS)) ci.cancel();
    }

    @Inject(method = "renderSunriseAndSunset", at = @At("HEAD"), cancellable = true)
    private void combatant$noRenderSunrise(RenderPass pass, PoseStack poseStack, float angle, Vector4fc color, CallbackInfo ci) {
        if (combatant$noRenderOff(NoRender.OPTION_SUN)) ci.cancel();
    }
}
