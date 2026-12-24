/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.PacketEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.render.effects.shockwave.ExplosionSignals;
import combatant.client.render.effects.shockwave.WorldExplosionWaves;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@ModuleInfo(id = "explosionwave", displayName = "ExplosionWave", category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.COSMETIC, description = "module.explosionwave.description")
public final class ExplosionWave extends Module implements WorldRenderContributions.PostEffects {
    private static final BooleanGroupValue.Member OPTION_CHROMATIC = BooleanGroupValue.Member.of("chromatic", true);
    private static final BooleanGroupValue.Member OPTION_FLASH = BooleanGroupValue.Member.of("flash", true);
    private static final BooleanGroupValue.Member OPTION_SHAKE = BooleanGroupValue.Member.of("shake", true);
    @SettingId private final NumberValue<Integer> lifetime = new NumberValue<Integer>("lifetime", 2000, 600, 3000);
    @SettingId private final NumberValue<Float> radius = new NumberValue<Float>("radius", 15.0f, 5.0f, 30.0f);
    @SettingId private final NumberValue<Float> distance = new NumberValue<Float>("distance", 50.0f, 10.0f, 96.0f);
    @SettingId private final NumberValue<Float> distortion = new NumberValue<Float>("distortion", 3.0f, 0.0f, 3.0f);
    @SettingId private final NumberValue<Integer> thickness = new NumberValue<Integer>("thickness", 25, 10, 60);
    @SettingId private final BooleanValue depthTest = new BooleanValue("depth_test", true);
    @SettingId("effects") private final BooleanGroupValue effects = new BooleanGroupValue("effects", List.of(OPTION_CHROMATIC, OPTION_FLASH, OPTION_SHAKE))
            .legacyKey(OPTION_CHROMATIC, "chromatic")
            .legacyKey(OPTION_FLASH, "flash")
            .legacyKey(OPTION_SHAKE, "shake");
    @SettingId private final NumberValue<Float> chromaticStrength = new NumberValue<Float>("chromatic_strength", 1.5f, 0.0f, 3.0f).visibleWhen(() -> effects.get(OPTION_CHROMATIC));
    @SettingId private final NumberValue<Integer> flashStrength = new NumberValue<Integer>("flash_strength", 50, 0, 100).visibleWhen(() -> effects.get(OPTION_FLASH));
    @SettingId private final BooleanValue themeColor = new BooleanValue("theme_color", true).visibleWhen(() -> effects.get(OPTION_FLASH));
    @SettingId private final RGBAColorValue flashColor = new RGBAColorValue("flash_color", "#FFFFFFFF").visibleWhen(() -> effects.get(OPTION_FLASH) && !themeColor.get());
    @SettingId private final NumberValue<Float> shakeStrength = new NumberValue<Float>("shake_strength", 1.5f, 0.0f, 3.0f).visibleWhen(() -> effects.get(OPTION_SHAKE));
    @SettingId private final NumberValue<Integer> shakeTime = new NumberValue<Integer>("shake_time", 1000, 200, 1500).visibleWhen(() -> effects.get(OPTION_SHAKE));
    private final Minecraft mc = Minecraft.getInstance();
    private final ExplosionSignals signals = new ExplosionSignals();
    private final List<Wave> waves = new ArrayList<>();
    private final List<Wave> shakes = new ArrayList<>();
    private ClientLevel level;

    @Override public void onEnable() { reset(); level = mc.level; }
    @Override public void onDisable() { reset(); level = null; }

    private void reset() {
        signals.clear(); waves.clear(); shakes.clear();
        WorldExplosionWaves.clear();
    }

    private boolean syncLevel() {
        if (level != mc.level) { reset(); level = mc.level; }
        return level != null && mc.player != null;
    }

    @EventHandler
    private void onPacket(PacketEvent.ReceivePost event) {
        if (!isEnabled() || !syncLevel()) return;
        long now = now();
        if (event.getPacket() instanceof ClientboundExplodePacket packet) {
            ParticleOptions particle = packet.explosionParticle().orElse(null);
            var type = particle == null ? null : particle.getType();
            if (type == ParticleTypes.GUST || type == ParticleTypes.SMALL_GUST
                    || type == ParticleTypes.GUST_EMITTER_SMALL || type == ParticleTypes.GUST_EMITTER_LARGE) return;
            Vec3 pos = packet.center();
            signals.accept(new ExplosionSignals.Signal(pos.x, pos.y, pos.z, packet.radius(), now, ExplosionSignals.Source.PACKET));
        } else if (event.getPacket() instanceof ClientboundSoundPacket packet
                && packet.getSound().value().location().toString().equals("minecraft:entity.generic.explode")) {
            signals.accept(new ExplosionSignals.Signal(packet.getX(), packet.getY(), packet.getZ(), 4.0f, now, ExplosionSignals.Source.SOUND));
        } else if (event.getPacket() instanceof ClientboundLevelParticlesPacket packet) {
            var type = packet.particle().getType();
            if (type == ParticleTypes.EXPLOSION || type == ParticleTypes.EXPLOSION_EMITTER) {
                signals.accept(new ExplosionSignals.Signal(packet.x(), packet.y(), packet.z(),
                        type == ParticleTypes.EXPLOSION_EMITTER ? 4.0f : 2.0f, now, ExplosionSignals.Source.PARTICLE));
            }
        }
    }

    @Override public void onTick() { update(); }

    private void update() {
        if (!isEnabled() || !syncLevel()) return;
        long now = now();
        for (ExplosionSignals.Signal signal : signals.drain(now)) {
            Vec3 center = new Vec3(signal.x(), signal.y(), signal.z());
            double d = mc.player.position().distanceTo(center);
            if (d >= distance.get()) continue;
            float falloff = (float) Math.pow(1.0 - d / distance.get(), 1.5);
            float power = Math.clamp(signal.power() / 4.0f, 0.6f, 2.5f);
            long started = signal.source() == ExplosionSignals.Source.PACKET ? signal.time() : now;
            Wave wave = new Wave(center, power, falloff, started);
            if (waves.size() >= WorldExplosionWaves.MAX_WAVES) waves.removeFirst();
            waves.add(wave);
            if (effects.get(OPTION_SHAKE)) {
                if (shakes.size() >= WorldExplosionWaves.MAX_WAVES) shakes.removeFirst();
                shakes.add(wave);
            }
        }
        waves.removeIf(w -> now - w.started >= lifetime.get());
        shakes.removeIf(w -> now - w.started >= shakeTime.get());
    }

    @Override public void prepareWorldEffects(float tickDelta) {
        update();
        if (!isEnabled() || waves.isEmpty()) return;
        long now = now();
        List<WorldExplosionWaves.Shell> shells = new ArrayList<>(waves.size());
        for (Wave wave : waves) {
            float t = Math.clamp((now - wave.started) / (float) lifetime.get(), 0.0f, 1.0f);
            float maxRadius = radius.get() * wave.power;
            float currentRadius = Math.max(0.05f, maxRadius * t * (2.0f - t));
            float envelope = Math.min(t / 0.05f, 1.0f) * Math.min((1.0f - t) / 0.4f, 1.0f) * wave.falloff;
            float pulse = effects.get(OPTION_FLASH) ? Math.max(0.0f, 1.0f - t / 0.12f) * wave.falloff * flashStrength.get() / 100.0f : 0.0f;
            if (envelope > 0.0001f || pulse > 0.0001f) {
                shells.add(new WorldExplosionWaves.Shell(wave.center, currentRadius,
                        Math.max(0.3f, maxRadius * thickness.get() / 100.0f), envelope,
                        0.022f * distortion.get() * envelope, pulse));
            }
        }
        int argb = themeColor.get() ? AnimatedRenderColors.resolve(AnimatedRenderColors.Mode.THEME, 18, 0, 0xFFFFFFFF, 0xFFFFFFFF)
                : flashColor.getArgb();
        WorldExplosionWaves.submit(shells, depthTest.get(), effects.get(OPTION_CHROMATIC) ? 0.35f * chromaticStrength.get() : 0.0f, argb);
    }

    public Shake cameraShake() {
        if (!isEnabled() || !syncLevel() || !effects.get(OPTION_SHAKE) || shakes.isEmpty()) return Shake.NONE;
        long now = now();
        float yaw = 0, pitch = 0;
        for (Wave wave : shakes) {
            float t = Math.clamp((now - wave.started) / (float) shakeTime.get(), 0.0f, 1.0f);
            double phase = (now - wave.started) * 0.001 * 9.0 * Math.PI * 2.0 + wave.center.x * 0.37 + wave.center.z * 0.61;
            float amp = 3.5f * shakeStrength.get() * wave.power * wave.falloff * (1.0f - t) * (1.0f - t);
            yaw += (float) (0.72 * Math.sin(phase) + 0.28 * Math.sin(phase * 2.17 + 1.1)) * amp;
            pitch += (float) (0.75 * Math.cos(phase * 1.09 + 0.9) + 0.25 * Math.sin(phase * 1.73)) * amp * 0.8f;
        }
        return new Shake(Math.clamp(yaw, -12.0f, 12.0f), Math.clamp(pitch, -8.0f, 8.0f));
    }

    private static long now() { return System.nanoTime() / 1_000_000L; }
    private record Wave(Vec3 center, float power, float falloff, long started) {}
    public record Shake(float yaw, float pitch) { static final Shake NONE = new Shake(0, 0); }
}
