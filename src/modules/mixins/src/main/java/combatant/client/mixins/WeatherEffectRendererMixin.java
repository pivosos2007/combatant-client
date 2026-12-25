/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.NoRender;
import combatant.client.features.module.modules.visuals.ReimaginedVisual;
import combatant.client.render.engine.weather.WeatherColumnCulling;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.oit.OitStage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WeatherEffectRenderer.class, priority = 1200)
public abstract class WeatherEffectRendererMixin {
    @Unique private Frustum combatant$weatherFrustum;
    @Unique private int combatant$weatherCameraY;
    @Unique private int combatant$weatherRadius;
    @Unique private boolean combatant$weatherCullingReady;

    @Inject(
            method = "extractRenderState(Lnet/minecraft/client/multiplayer/ClientLevel;FLnet/minecraft/world/phys/Vec3;" +
                    "Lnet/minecraft/client/renderer/state/level/WeatherRenderState;)V",
            at = @At("HEAD")
    )
    private void combatant$beginWeatherCulling(ClientLevel level, float partialTick, Vec3 cameraPos,
                                               WeatherRenderState state, CallbackInfo ci) {
        combatant$weatherCullingReady = false;
        combatant$weatherFrustum = null;
        if (cameraPos == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.gameRenderer == null || minecraft.options == null) return;
        Camera camera = minecraft.gameRenderer.mainCamera();
        if (camera == null || !camera.isInitialized() || camera.isPanoramicMode()) return;
        Frustum frustum = camera.getCullFrustum();
        if (frustum == null) return;
        Integer radiusOption = minecraft.options.weatherRadius().get();
        int radius = radiusOption == null ? 0 : radiusOption;
        if (radius <= 0) return;
        combatant$weatherFrustum = frustum;
        combatant$weatherCameraY = Mth.floor(cameraPos.y());
        combatant$weatherRadius = radius;
        combatant$weatherCullingReady = true;
    }

    @Inject(
            method = "extractRenderState(Lnet/minecraft/client/multiplayer/ClientLevel;FLnet/minecraft/world/phys/Vec3;" +
                    "Lnet/minecraft/client/renderer/state/level/WeatherRenderState;)V",
            at = @At("RETURN")
    )
    private void combatant$endWeatherCulling(ClientLevel level, float partialTick, Vec3 cameraPos,
                                             WeatherRenderState state, CallbackInfo ci) {
        combatant$weatherCullingReady = false;
        combatant$weatherFrustum = null;
    }

    /**
     * Prevent vanilla rain columns from even being populated. Snow and the rest of the
     * weather renderer keep their normal execution. Procedural rain does not read them.
     */
    @WrapOperation(
            method = "extractRenderState(Lnet/minecraft/client/multiplayer/ClientLevel;FLnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/state/level/WeatherRenderState;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientLevel;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;")
    )
    private Biome.Precipitation combatant$replaceVanillaRain(ClientLevel level, BlockPos position,
                                                               Operation<Biome.Precipitation> original) {
        Biome.Precipitation precipitation = original.call(level, position);
        if (precipitation == Biome.Precipitation.NONE) return precipitation;
        if (precipitation == Biome.Precipitation.RAIN && ReimaginedVisual.shouldSuppressVanillaRainStatic()) {
            return Biome.Precipitation.NONE;
        }
        if (combatant$weatherCullingReady && position != null
                && WeatherColumnCulling.shouldCull(combatant$weatherFrustum, position.getX(), position.getZ(),
                combatant$weatherCameraY, combatant$weatherRadius)) {
            return Biome.Precipitation.NONE;
        }
        return precipitation;
    }

    @Inject(method = "render(Lnet/minecraft/client/renderer/state/level/WeatherRenderState;Lcom/mojang/renderpearl/api/commands/RenderPass;Lnet/minecraft/client/renderer/oit/OitStage;)V", at = @At("HEAD"), cancellable = true)
    private void combatant$noRenderWeather(WeatherRenderState state, RenderPass renderPass, OitStage oitStage, CallbackInfo ci) {
        NoRender noRender = Modules.get(NoRender.class);
        if (noRender != null && noRender.offWorld(NoRender.OPTION_WEATHER)) {
            ci.cancel();
        }
    }
}
