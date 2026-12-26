/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import java.util.List;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.modules.visuals.damage.DamageFeedbackState;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.uniform.impl.DamageTintUniforms;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.util.Mth;

@ModuleInfo(id = "damagetint", displayName = "DamageTint", category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.damagetint.description")
public class DamageTint extends Module implements PostProcessPass, PostProcessManager.Owner {
    @Override
    public java.util.List<PostProcessPass> postProcessPasses() {
        return java.util.List.of(this);
    }


    private static final String SETTING_START_HP = "start_hp";
    private static final String SETTING_FULL_HP = "full_hp";
    private static final String SETTING_VIGNETTE = "vignette";
    private static final String SETTING_DESAT = "desat";
    private static final String SETTING_CONTRAST = "contrast";
    private static final String SETTING_PULSE = "pulse";
    private static final String SETTING_PULSE_SPEED = "pulse_speed";
    private static final String SETTING_PULSE_MIN = "pulse_min";
    private static final String SETTING_PULSE_MAX = "pulse_max";
    private static final String SETTING_FADE_IN = "fade_in";
    private static final String SETTING_FADE_OUT = "fade_out";
    private static final String SETTING_IMPACT = "impact";
    private static final String SETTING_IMPACT_STRENGTH = "impact_strength";
    private static final String SETTING_RED_INTENSITY = "red_intensity";
    private static final String SETTING_EDGE_FLASH = "edge_flash";
    private static final String SETTING_CHROMATIC = "chromatic";
    private static final String SETTING_DISTORTION = "distortion";

    private final Minecraft mc = Minecraft.getInstance();
    private final DamageFeedbackState feedbackState = new DamageFeedbackState();

    // Persistent low-health channel.
    @SettingId(SETTING_START_HP) private final NumberValue<Integer> startHearts =
            new NumberValue<Integer>("damageTintStartHearts", 20, 1, 80);
    @SettingId(SETTING_FULL_HP) private final NumberValue<Integer> fullHearts =
            new NumberValue<Integer>("damageTintFullHearts", 8, 1, 80);
    @SettingId(SETTING_VIGNETTE) private final NumberValue<Float> vignetteStrength =
            new NumberValue<Float>("damageTintVignette", 0.55f, 0.0f, 1.0f);
    @SettingId(SETTING_DESAT) private final NumberValue<Float> desatStrength =
            new NumberValue<Float>("damageTintDesat", 0.30f, 0.0f, 1.0f);
    @SettingId(SETTING_CONTRAST) private final NumberValue<Float> contrastStrength =
            new NumberValue<Float>("damageTintContrast", 0.20f, 0.0f, 1.0f);
    @SettingId(SETTING_PULSE) private final BooleanValue pulse =
            new BooleanValue("damageTintPulse", true);
    @SettingId(SETTING_PULSE_SPEED) private final NumberValue<Float> pulseSpeed =
            new NumberValue<Float>("damageTintPulseSpeed", 0.8f, 0.1f, 4.0f).visibleWhen(pulse::get);
    @SettingId(SETTING_PULSE_MIN) private final NumberValue<Float> pulseMin =
            new NumberValue<Float>("damageTintPulseMin", 0.05f, 0.0f, 1.0f).visibleWhen(pulse::get);
    @SettingId(SETTING_PULSE_MAX) private final NumberValue<Float> pulseMax =
            new NumberValue<Float>("damageTintPulseMax", 0.18f, 0.0f, 1.0f).visibleWhen(pulse::get);
    @SettingId(SETTING_FADE_IN) private final NumberValue<Float> fadeInSeconds =
            new NumberValue<Float>("damageTintFadeIn", 0.30f, 0.05f, 2.0f);
    @SettingId(SETTING_FADE_OUT) private final NumberValue<Float> fadeOutSeconds =
            new NumberValue<Float>("damageTintFadeOut", 0.50f, 0.05f, 3.0f);

    // Event-driven damage impulse channel.
    @SettingId(SETTING_IMPACT) private final BooleanValue impact =
            new BooleanValue("damageTintImpact", true);
    @SettingId(SETTING_IMPACT_STRENGTH) private final NumberValue<Float> impactStrength =
            new NumberValue<Float>("damageTintImpactStrength", 1.0f, 0.0f, 2.0f).visibleWhen(impact::get);
    @SettingId(SETTING_RED_INTENSITY) private final NumberValue<Float> redIntensity =
            new NumberValue<Float>("damageTintRedIntensity", 0.90f, 0.0f, 2.0f).visibleWhen(impact::get);
    @SettingId(SETTING_EDGE_FLASH) private final NumberValue<Float> edgeFlash =
            new NumberValue<Float>("damageTintEdgeFlash", 0.95f, 0.0f, 2.0f).visibleWhen(impact::get);
    @SettingId(SETTING_CHROMATIC) private final NumberValue<Float> chromatic =
            new NumberValue<Float>("damageTintChromatic", 0.75f, 0.0f, 2.0f).visibleWhen(impact::get);
    @SettingId(SETTING_DISTORTION) private final NumberValue<Float> distortion =
            new NumberValue<Float>("damageTintDistortion", 0.22f, 0.0f, 1.0f).visibleWhen(impact::get);

    private float smoothLowHealth;
    private long lastLowHealthUpdateMs;

    @Override
    public boolean isActive() {
        if (!isEnabled() || mc.player == null || mc.level == null) return false;
        if (smoothLowHealth > 0.001f || getLowHealthTarget() > 0.001f) return true;
        return impact.get() && feedbackState.snapshot().strength() > 0.001f;
    }

    @Override
    public int getPriority() {
        return 10;
    }

    @Override
    public Phase getPhase() {
        return Phase.POST_HAND;
    }

    @Override
    public void onEnable() {
        feedbackState.reset(mc.player);
        smoothLowHealth = 0.0f;
        lastLowHealthUpdateMs = 0L;
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (!isEnabled() || mc.player == null || mc.level == null) return;
        if (!(event.getPacket() instanceof ClientboundDamageEventPacket damage)) return;

        Camera camera = mc.gameRenderer != null ? mc.gameRenderer.mainCamera() : null;
        feedbackState.onDamageSignal(damage, mc.player, mc.level, camera);
    }

    @EventHandler
    private void onPacketReceivePost(PacketEvent.ReceivePost event) {
        if (!isEnabled() || mc.player == null || mc.level == null) return;

        Object packet = event.getPacket();
        boolean healthUpdate = packet instanceof ClientboundSetHealthPacket;
        boolean playerDataUpdate = packet instanceof ClientboundSetEntityDataPacket data && data.id() == mc.player.getId();
        if (!healthUpdate && !playerDataUpdate) return;

        feedbackState.sample(mc.player);
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        if (!isEnabled()) return;
        feedbackState.sample(mc.player);
    }

    @Override
    public boolean render(PostProcessExecutionContext execution) {
        if (execution == null) return false;
        GpuTextureView src = execution.source();
        GpuTextureView dst = execution.destination();
        if (!isEnabled() || mc.player == null || mc.level == null || src == null || dst == null) return false;

        float lowT = smoothLowHealthTowards(getLowHealthTarget());

        float lowStrength = lowT * vignetteStrength.get();
        float desat = lowT * desatStrength.get();
        float contrast = lowT * contrastStrength.get();
        float lowPulse = 0.0f;
        if (pulse.get() && lowT > 0.0f) {
            float time = (System.currentTimeMillis() % 100000L) / 1000.0f;
            float wave01 = Mth.sin(time * pulseSpeed.get() * 6.2831855f) * 0.5f + 0.5f;
            float amplitude = Mth.lerp(lowT, pulseMin.get(), pulseMax.get());
            lowPulse = wave01 * amplitude;
            lowStrength *= 1.0f + lowPulse;
        }

        DamageFeedbackState.ImpactSnapshot hit = impact.get()
                ? feedbackState.snapshot()
                : DamageFeedbackState.ImpactSnapshot.NONE;

        float hitStrength = hit.strength() * impactStrength.get();
        float hitRed = hit.redPressure() * redIntensity.get();
        float hitEdge = hit.edgeFlash() * edgeFlash.get();
        float hitChroma = hit.chromatic() * chromatic.get();
        float hitDistortion = hit.distortion() * distortion.get();

        if (lowStrength <= 0.001f
                && desat <= 0.001f
                && contrast <= 0.001f
                && hitStrength <= 0.001f
                && hitEdge <= 0.001f
                && hitChroma <= 0.001f
                && hitRed <= 0.001f) {
            return false;
        }

        DamageTintUniforms.update(
                lowStrength,
                desat,
                contrast,
                lowPulse,
                hitStrength,
                hitRed,
                hitEdge,
                hitChroma,
                hit.directionX(),
                hit.directionY(),
                hit.directional(),
                hitDistortion
        );

        FullScreenRenderer.begin("Combatant Damage Feedback")
                .attachment(dst)
                .pipeline(ScreenEffectPipelines.DAMAGE_TINT)
                .uniform("DamageTint", DamageTintUniforms.get())
                .sampler("u_Texture", src, PostProcessManager.getSampler())
                .end();

        return true;
    }

    @Override
    public void onDisable() {
        feedbackState.reset(null);
        smoothLowHealth = 0.0f;
        lastLowHealthUpdateMs = 0L;
    }

    private float getLowHealthTarget() {
        if (mc.player == null) return 0.0f;
        float hp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        float hpGate = Mth.floor(hp * 2.0f) / 2.0f;
        float start = startHearts.get().floatValue();
        float full = fullHearts.get().floatValue();
        if (start < full) {
            float tmp = start;
            start = full;
            full = tmp;
        }
        float range = Math.max(0.1f, start - full);
        return Math.clamp((start - hpGate) / range, 0.0f, 1.0f);
    }

    private float smoothLowHealthTowards(float target) {
        long now = System.currentTimeMillis();
        float dt = lastLowHealthUpdateMs == 0L ? 0.016f : (now - lastLowHealthUpdateMs) / 1000.0f;
        lastLowHealthUpdateMs = now;

        float in = Math.max(0.01f, fadeInSeconds.get());
        float out = Math.max(0.01f, fadeOutSeconds.get());
        float rate = target >= smoothLowHealth ? (1.0f / in) : (1.0f / out);
        float step = Math.clamp(rate * dt, 0.0f, 1.0f);
        smoothLowHealth += (target - smoothLowHealth) * step;
        smoothLowHealth = Math.clamp(smoothLowHealth, 0.0f, 1.0f);
        return smoothLowHealth;
    }
}
