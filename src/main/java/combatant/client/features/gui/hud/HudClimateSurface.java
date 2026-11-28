/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.hud;

import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiMaterialComponent;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.material.UiGlassVisual;
import combatant.client.render.engine.ui.material.UiMaterialClimateSpec;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.world.environment.BiomeClimateSample;
import combatant.client.render.engine.world.environment.BiomeClimateSampler;
import combatant.client.render.engine.world.environment.PrecipitationKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;

/**
 * Camera-local, purely visual climate state for UI materials.
 *
 * Precipitation uses the effective Level weather, including enabled WorldTweaks
 * overrides, and vanilla per-position exposure checks at the player's eyes.
 * Leaving water is a separate, short-lived deposition event.
 * No packets, simulated player flags, or world-render rain state are altered.
 * Captured only on the render/client thread, never inside a fragment draw.
 */
public final class HudClimateSurface {
    public record Sample(float rain, float snow, float waterExit, float frost, float humidity,
                         float condensation, float heat) {
        public static final Sample DRY = new Sample(0f, 0f, 0f, 0f, 0f, 0f, 0f);
        public boolean active() {
            return rain + snow + waterExit + frost + condensation + heat > 0.012f
                    || HudClimateSurface.residualWaterActive();
        }
    }

    private static final UiGlassVisual CLIMATE_VISUAL = UiGlassVisual.shader("ui/glass/ui_glass_climate.frag", 16.0f);
    private static final ThreadLocal<Boolean> ENABLED = ThreadLocal.withInitial(() -> true);
    private static final ThreadLocal<Integer> HUD_SCOPES = ThreadLocal.withInitial(() -> 0);
    private static ClientLevel previousLevel;
    private static long previousMillis = -1L;
    private static boolean previousInWater;
    private static float rain, snow, water, waterReservoir, frost, humidity, condensation, heat;
    private static float surfaceTemperature;
    // Keep submitting the optical layer while previously deposited rain drains.
    // This is a rendering lifetime, not another water-simulation timer.
    private static long wetUntilMillis;
    // Changes ONLY on an actual submerged -> air transition. Not a wetness level.
    private static int waterExitSequence;
    private static long waterExitAtMillis;
    private static Sample last = Sample.DRY;
    private static CombatantRhi capabilityBackend;
    private static boolean capabilitySupported;

    private HudClimateSurface() { }

    /** Per-widget opt-out; scopes capture while constructing deferred draw commands. */
    public static void withEnabled(boolean enabled, Runnable draw) {
        boolean previous = ENABLED.get();
        ENABLED.set(previous && enabled);
        HUD_SCOPES.set(HUD_SCOPES.get() + 1);
        try { draw.run(); } finally {
            ENABLED.set(previous);
            HUD_SCOPES.set(Math.max(0, HUD_SCOPES.get() - 1));
        }
    }

    public static Sample sample() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            if (previousLevel != null)
                combatant.client.render.engine.renderer.ui.impl.UiClimateField.invalidate();
            previousLevel = null;
            previousMillis = -1L;
            previousInWater = false;
            rain = snow = water = waterReservoir = frost = humidity = condensation = heat = 0f;
            surfaceTemperature = 0f;
            wetUntilMillis = 0L;
            waterExitSequence = 0;
            waterExitAtMillis = 0L;
            return last = Sample.DRY;
        }
        ClientLevel level = mc.level;
        long now = Util.getMillis();
        if (previousLevel != level) {
            combatant.client.render.engine.renderer.ui.impl.UiClimateField.invalidate();
            previousLevel = level;
            previousMillis = now;
            previousInWater = mc.player.isInWater() || mc.player.isUnderWater();
            rain = snow = water = waterReservoir = frost = humidity = condensation = heat = 0f;
            wetUntilMillis = 0L;
            waterExitSequence = 0;
            waterExitAtMillis = 0L;
            BlockPos initialPos = BlockPos.containing(mc.player.getEyePosition());
            surfaceTemperature = BiomeClimateSampler.sampleAt(level, initialPos.getX(),
                    initialPos.getY(), initialPos.getZ()).effectiveTemperature();
        }
        // Sample the world at most 20 times per second regardless of HUD count.
        if (now - previousMillis < 50L) return last;
        float dt = Math.min(Math.max(now - previousMillis, 0L) / 1000f, 0.25f);
        previousMillis = now;

        // A local exposure check must follow the player/camera, not a global
        // weather boolean: standing under a roof must stop NEW rain deposition.
        BlockPos pos = BlockPos.containing(mc.player.getEyePosition());
        boolean submerged = mc.player.isInWater() || mc.player.isUnderWater();
        if (previousInWater && !submerged) {
            waterReservoir = 1.0f;
            ++waterExitSequence;
            waterExitAtMillis = now;
        }
        previousInWater = submerged;

        // Level.getRainLevel and isRainingAt include the active WorldTweaks
        // visual weather mode. isRainingAt also checks precipitation type,
        // sky exposure, and the blocking heightmap at the player's eyes.
        float levelRain = clamp01(level.getRainLevel(1.0f));
        boolean rainExposed = !submerged && level.isRainingAt(pos);
        BiomeClimateSample biome = BiomeClimateSampler.sampleAt(level, pos.getX(), pos.getY(), pos.getZ());
        // Snow shares the same spatial exposure test as rain, using the
        // effective WorldTweaks-aware rain level and the biome's SNOW type.
        boolean snowExposed = !submerged && level.isRaining() && biome.valid()
                && biome.precipitation() == PrecipitationKind.SNOW
                && level.canSeeSky(pos)
                && level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos).getY() <= pos.getY();
        float airTemperature = biome.valid() ? biome.effectiveTemperature() : 0.50f;
        float targetFrost = biome.valid()
                ? clamp01((0.22f - airTemperature) * 1.65f)
                : 0f;
        // Biome downfall is a humidity proxy, not an actual relative humidity measurement.
        float targetHumidity = biome.valid() ? biome.humidityBaseline() : 0f;
        rain = smooth(rain, rainExposed ? levelRain : 0f, dt, rainExposed ? 2.3f : 7.0f);
        snow = smooth(snow, snowExposed ? levelRain : 0f, dt, snowExposed ? 3.5f : 7f);
        water = smooth(water, waterReservoir, dt, waterReservoir > water ? 0.65f : 4.0f);
        waterReservoir = smooth(waterReservoir, 0f, dt, 4.7f);
        if (Math.max(rain, water) > 0.07f) wetUntilMillis = now + 65_000L;
        frost = smooth(frost, targetFrost, dt, targetFrost > frost ? 13f : 8f);
        humidity = smooth(humidity, targetHumidity, dt, 3f);
        // A slowly responding glass surface can stay cooler than suddenly
        // warming humid air. Downfall is a proxy, not measured dew-point data.
        surfaceTemperature = smooth(surfaceTemperature, airTemperature, dt, 11f);
        float targetCondensation = biome.valid()
                ? clamp01((airTemperature - surfaceTemperature - 0.045f) *
                        Math.max(0f, targetHumidity - 0.35f) * 2.4f) : 0f;
        condensation = smooth(condensation, targetCondensation, dt,
                targetCondensation > condensation ? 3f : 8f);
        heat = smooth(heat, biome.valid() ? clamp01((airTemperature - 0.82f) * 1.9f) : 0f,
                dt, 5f);
        return last = new Sample(rain, snow, water, frost, humidity, condensation, heat);
    }

    /** Edge-triggered water emergence sequence for one-shot GPU deposition. */
    public static int waterExitSequence() {
        sample();
        return waterExitSequence;
    }

    /** Timestamp of the latest water-exit edge. It must not be replayed when a
     * previously hidden UI is opened long after leaving the water. */
    public static long waterExitAtMillis() {
        sample();
        return waterExitAtMillis;
    }

    /** Climate for an ordinary physical surface, not a glass-only effect. */
    public static boolean materialHudScopeActive() {
        return HUD_SCOPES.get() > 0 && ENABLED.get();
    }

    public static UiMaterialClimateSpec materialClimate() {
        if (!materialHudScopeActive())
            return UiMaterialClimateSpec.DRY;
        Sample s = sample();
        if (!s.active() || !gpuClimateSupported())
            return UiMaterialClimateSpec.DRY;
        return new UiMaterialClimateSpec(
                s.rain(), s.waterExit(), s.frost(), s.snow(), s.condensation(),
                residualWaterActive());
    }

    /** Optional climate coat for opaque, matte, cellular and metallic HUD materials. */
    public static void drawMaterialClimate(UiDrawContext renderer,
                                           UiPrimitive primitive,
                                           float opacity) {
        if (renderer == null || primitive == null || opacity <= 0f) return;
        var values = materialClimate();
        if (!values.active()) return;
        renderer.submit(UiMaterialComponent.climatePrimitive(primitive,
                UiPaint.solid(
                        (Math.round(Math.min(1f, opacity) * 255f) << 24) | 0x00FFFFFF), values));
    }

    public static void declarePrewarm(RenderPrewarmCollectEvent event) {
        if (event != null) event.glassVisual(CLIMATE_VISUAL);
    }

    /** A single custom glass pass: rain beads, exit-water streaks and frost edging. */
    public static UiGlassVisual glassVisual(boolean enabled) {
        if (!enabled || !ENABLED.get()) return UiGlassVisual.DEFAULT;
        Sample s = sample();
        if (!s.active() || !gpuClimateSupported()) return UiGlassVisual.DEFAULT;
        return CLIMATE_VISUAL.withVector(0, s.rain(), s.waterExit(), s.frost(), s.snow())
                .withVector(1, s.humidity(), s.condensation(), s.heat(), 0.0f);
    }

    /** Avoid submitting climate shaders when the active GPU cannot run the shared field. */
    private static boolean gpuClimateSupported() {
        if (RenderSystem.tryGetDevice() == null) return false;
        CombatantRhi backend = CombatantRenderSystem.rhi();
        if (backend != capabilityBackend) {
            var capabilities = backend.capabilities();
            capabilitySupported = capabilities.nativeComputeSubmission()
                    && capabilities.imageLoadStore();
            capabilityBackend = backend;
        }
        return capabilitySupported;
    }

    private static boolean residualWaterActive() {
        return wetUntilMillis > 0L && Util.getMillis() < wetUntilMillis;
    }

    private static float smooth(float current, float target, float dt, float tau) {
        return current + (target - current) * (1f - (float) Math.exp(-dt / tau));
    }

    private static float clamp01(float v) { return Math.max(0f, Math.min(1f, v)); }
}
