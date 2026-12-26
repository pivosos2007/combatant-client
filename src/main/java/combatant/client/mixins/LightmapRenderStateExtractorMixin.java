/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.events.Events;
import combatant.client.events.impl.LightmapModifyEvent;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.Freecam;
import combatant.client.features.module.modules.visuals.FullBright;
import combatant.client.render.engine.light.LightmapState;
import combatant.client.render.engine.light.LightmapUpdateGate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.EndFlashState;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.world.attribute.EnvironmentAttributeProbe;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightmapRenderStateExtractor.class)
public abstract class LightmapRenderStateExtractorMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private GameRenderer renderer;
    @Unique private final LightmapUpdateGate combatant$lightmapGate = new LightmapUpdateGate();

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void combatant$skipUnchangedTick(CallbackInfo ci) {
        if (combatant$shouldSkipTick()) ci.cancel();
    }

    @Unique
    private boolean combatant$shouldSkipTick() {
        ClientLevel level = minecraft != null ? minecraft.level : null;
        LocalPlayer player = minecraft != null ? minecraft.player : null;
        if (level == null || player == null || minecraft.options == null || renderer == null
                || renderer.mainCamera() == null) {
            combatant$lightmapGate.reset();
            return false;
        }
        EnvironmentAttributeProbe probe = renderer.mainCamera().attributeProbe();
        if (probe == null) {
            combatant$lightmapGate.reset();
            return false;
        }
        Vector3fc blockTint = probe.getValue(EnvironmentAttributes.BLOCK_LIGHT_TINT, 1.0f);
        Float skyFactorValue = probe.getValue(EnvironmentAttributes.SKY_LIGHT_FACTOR, 1.0f);
        Vector3fc skyColor = probe.getValue(EnvironmentAttributes.SKY_LIGHT_COLOR, 1.0f);
        Vector3fc ambientColor = probe.getValue(EnvironmentAttributes.AMBIENT_LIGHT_COLOR, 1.0f);
        Vector3fc nightVisionColor = probe.getValue(EnvironmentAttributes.NIGHT_VISION_COLOR, 1.0f);
        float skyFactor = skyFactorValue == null ? 0.0f : skyFactorValue;

        boolean lightningHidden = minecraft.options.hideLightningFlash().get();
        boolean endFlashActive = false;
        if (!lightningHidden) {
            EndFlashState flash = level.endFlashState();
            endFlashActive = flash != null && flash.getIntensity(1.0f) > 0.0f;
        }
        MobEffectInstance nightVision = player.getEffect(MobEffects.NIGHT_VISION);
        boolean nightVisionActive = nightVision != null;
        boolean nightVisionFading = nightVisionActive && nightVision.endsWithin(200);
        boolean darkness = player.hasEffect(MobEffects.DARKNESS);
        boolean conduit = player.hasEffect(MobEffects.CONDUIT_POWER);
        FullBright fullBright = Modules.get(FullBright.class);
        Freecam freecam = Modules.get(Freecam.class);
        boolean overrideActive = LightmapState.getOverrideAmbient() >= 0.0f
                || (fullBright != null && fullBright.isEnabled())
                || (freecam != null && freecam.useFullBright());
        boolean forcedRefresh = overrideActive || nightVisionFading || darkness || endFlashActive;

        LightmapUpdateGate.Sample sample = new LightmapUpdateGate.Sample(
                level,
                player,
                level.dimensionType(),
                forcedRefresh,
                component(blockTint, 0), component(blockTint, 1), component(blockTint, 2),
                skyFactor,
                component(skyColor, 0), component(skyColor, 1), component(skyColor, 2),
                component(ambientColor, 0), component(ambientColor, 1), component(ambientColor, 2),
                component(nightVisionColor, 0), component(nightVisionColor, 1), component(nightVisionColor, 2),
                minecraft.options.gamma().get().floatValue(),
                minecraft.options.darknessEffectScale().get().floatValue(),
                renderer.bossOverlayWorldDarkening(1.0f),
                player.getWaterVision(),
                nightVisionActive,
                conduit,
                lightningHidden
        );
        return !combatant$lightmapGate.shouldUpdate(sample);
    }

    @Unique
    private static float component(Vector3fc vector, int axis) {
        if (vector == null) return 0.0f;
        return axis == 0 ? vector.x() : axis == 1 ? vector.y() : vector.z();
    }

    @Inject(method = "extract", at = @At("TAIL"))
    private void combatant$modifyLightmapState(LightmapRenderState state, float tickDelta, CallbackInfo ci) {
        if (state == null) return;

        LightmapModifyEvent event = new LightmapModifyEvent(state);
        Events.BUS.post(event);

        if (event.isModified()) {
            state.needsUpdate = true;
            LightmapState.setAmbient(event.originalBrightness(), state.brightness);
        }
    }
}
