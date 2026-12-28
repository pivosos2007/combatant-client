/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import combatant.client.config.CommonSetting;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.relations.CategoryService;
import combatant.client.mixininterface.IEntity;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.render.effects.orbit.WorldOrbitGravity;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.TextureStorage;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.math.RenderMath;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.WorldSpriteEffects;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.util.target.TargetingUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

@ModuleInfo(id = "targetesp", displayName = "TargetESP", aliases = {"targetrender"}, category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.ESP,
        description = "module.targetesp.description")
public class TargetESP extends Module implements WorldRenderContributions.PostEffects, WorldRenderContributions.EntityOnlyDepthDemand, WorldRenderContributions.PostEffectOverlay {

    private static final String SETTING_MODE = "mode";
    private static final String SETTING_COLOR = "color";
    private static final String SETTING_COLOR_MODE = "color_mode";
    private static final String SETTING_COLOR_SPEED = "color_speed";
    private static final String SETTING_COLOR_PHASE = "color_phase";
    private static final String SETTING_COLOR_SPREAD = "color_spread";
    private static final String SETTING_COLOR2 = "color2";
    private static final String SETTING_USE_RELATION_COLORS = "use_relation_colors";
    private static final String SETTING_RELATION_COLOR_MIX = "relation_color_mix";
    private static final String SETTING_PLAYERS_ONLY = "players_only";
    private static final String SETTING_CROSSHAIR_TARGETS = "crosshair_targets";
    private static final String SETTING_ALPHA_ANIMATION_SPEED = "alpha_animation_speed";
    private static final String SETTING_ESP_LENGTH = "esp_length";
    private static final String SETTING_ESP_FACTOR = "esp_factor";
    private static final String SETTING_ESP_SHAKING = "esp_shaking";
    private static final String SETTING_ESP_AMPLITUDE = "esp_amplitude";
    private static final String SETTING_CAPTURE_TEXTURE = "capture_texture";
    private static final String SETTING_CAPTURE_SPIN_SPEED = "capture_spin_speed";
    private static final String SETTING_CAPTURE_HALO = "capture_halo";
    private static final String SETTING_CAPTURE_HALO_INTENSITY = "capture_halo_intensity";
    private static final String SETTING_CAPTURE_PULSE = "capture_pulse";
    private static final String SETTING_CAPTURE_PULSE_SPEED = "capture_pulse_speed";
    private static final String SETTING_RING_THICKNESS = "ring_thickness";
    private static final String SETTING_RING_INTENSITY = "ring_intensity";
    private static final String SETTING_RING_SPEED = "ring_speed";
    private static final String SETTING_ORBIT_DENSITY = "layout_density";
    private static final String SETTING_ORBIT_SPEED = "layout_speed";
    private static final String SETTING_ORBIT_SCALE = "layout_radius_scale";
    private static final String SETTING_CRYSTAL_HIT_RED = "crystal_hit_red";
    private static final String SETTING_CRYSTAL_COUNT = "crystal_count";
    private static final String SETTING_CRYSTAL_SIZE = "crystal_size";
    private static final String SETTING_CRYSTAL_ORBIT_RADIUS = "crystal_orbit_radius";
    private static final String SETTING_CRYSTAL_FINISH = "crystal_finish";
    private static final String SETTING_CRYSTAL_FINISH_INTENSITY = "crystal_finish_intensity";
    private static final float ALPHA_TICK_DT = 1.0f / 20.0f;
    private static final float ALPHA_SNAP_EPSILON = 0.02f;
    private static float prevCircleStep;
    private static float circleStep;
    private static double captureValue = 1.0;
    private static double prevCaptureValue;
    private static double captureSpeed = 1.0;
    private static double captureSpeedScale = 1.0;
    private static boolean captureFlipSpeed;
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId(SETTING_MODE) private final ModeValue espMode = new ModeValue("targetEspMode", "ghosts", "ghosts", "caustics", "ring", "capture_mark", "crystals", "orbit");
    @SettingId(SETTING_COLOR) private final RGBAColorValue colorValue = new RGBAColorValue("targetEspColor", "#FFFF5555");
    @SettingId(SETTING_COLOR_MODE) private final ModeValue colorMode = new ModeValue("targetEspColorMode", "Static", "Static", "Rainbow", "LightRainbow", "Sky", "Fade", "DoubleColor", "Analogous", "Theme").visibleWhen(() -> true);
    @SettingId(SETTING_COLOR_SPEED) private final NumberValue<Integer> colorSpeed =
            new NumberValue<Integer>("targetEspColorSpeed", 18, 2, 54).visibleWhen(() -> true);
    @SettingId(SETTING_COLOR_PHASE) private final NumberValue<Integer> colorPhase =
            new NumberValue<Integer>("targetEspColorPhase", 0, 0, 360);
    @SettingId(SETTING_COLOR_SPREAD) private final NumberValue<Integer> colorSpread =
            new NumberValue<Integer>("targetEspColorSpread", 90, -720, 720);
    @SettingId(SETTING_COLOR2) private final RGBAColorValue colorValue2 =
            new RGBAColorValue("targetEspColor2", "#FF55FFFF").visibleWhen(this::usesSecondaryColor);
    @CommonSetting("player.use_relations") @SettingId(SETTING_USE_RELATION_COLORS) private final BooleanValue useRelationColors =
            new BooleanValue("targetEspUseRelationColors", false);
    @SettingId(SETTING_RELATION_COLOR_MIX) private final NumberValue<Float> relationColorMix =
            new NumberValue<Float>("targetEspRelationColorMix", 1.0f, 0.0f, 1.0f).visibleWhen(useRelationColors::get);
    @SettingId(SETTING_PLAYERS_ONLY) private final BooleanValue playersOnly =
            new BooleanValue("targetEspPlayersOnly", false);
    @SettingId(SETTING_CROSSHAIR_TARGETS) private final BooleanValue crosshairTargets =
            new BooleanValue("targetEspCrosshairTargets", true);
    @SettingId(SETTING_ALPHA_ANIMATION_SPEED) private final NumberValue<Float> alphaAnimationSpeed =
            new NumberValue<Float>("targetEspAlphaAnimationSpeed", 8.0f, 2.0f, 10.0f);
    @SettingId(SETTING_ESP_LENGTH) private final NumberValue<Integer> espLength =
            new NumberValue<Integer>("targetEspLength", 14, 1, 40).visibleWhen(this::isGhostOrCausticsMode);
    @SettingId(SETTING_ESP_FACTOR) private final NumberValue<Integer> espFactor =
            new NumberValue<Integer>("targetEspFactor", 8, 1, 20).visibleWhen(this::isGhostOrCausticsMode);
    @SettingId(SETTING_ESP_SHAKING) private final NumberValue<Float> espShaking =
            new NumberValue<Float>("targetEspShaking", 1.8f, 1.5f, 10f).visibleWhen(this::isGhostMode);
    @SettingId(SETTING_ESP_AMPLITUDE) private final NumberValue<Float> espAmplitude =
            new NumberValue<Float>("targetEspAmplitude", 3f, 0.1f, 8f).visibleWhen(this::isGhostOrCausticsMode);
    @SettingId(SETTING_CAPTURE_TEXTURE) private final ModeValue captureTexture = new ModeValue("targetEspCaptureTexture", "capture1", "capture1", "capture2", "capture3", "capture4").visibleWhen(this::isCaptureMarkMode);
    @SettingId(SETTING_CAPTURE_SPIN_SPEED) private final NumberValue<Float> captureSpinSpeed =
            new NumberValue<Float>("targetEspCaptureSpinSpeed", 1.0f, 0.2f, 4.0f).visibleWhen(this::isCaptureMarkMode);
    @SettingId(SETTING_CAPTURE_HALO) private final BooleanValue captureHalo =
            new BooleanValue("targetEspCaptureHalo", true).visibleWhen(this::isCaptureMarkMode);
    @SettingId(SETTING_CAPTURE_HALO_INTENSITY) private final NumberValue<Float> captureHaloIntensity =
            new NumberValue<Float>("targetEspCaptureHaloIntensity", 0.52f, 0.05f, 1.25f).visibleWhen(() -> isCaptureMarkMode() && captureHalo.get());
    @SettingId(SETTING_CAPTURE_PULSE) private final BooleanValue capturePulse =
            new BooleanValue("targetEspCapturePulse", true).visibleWhen(this::isCaptureMarkMode);
    @SettingId(SETTING_CAPTURE_PULSE_SPEED) private final NumberValue<Float> capturePulseSpeed =
            new NumberValue<Float>("targetEspCapturePulseSpeed", 1.0f, 0.2f, 3.0f).visibleWhen(() -> isCaptureMarkMode() && capturePulse.get());
    // Shared single-pass materials for both textured TargetESP variants.
    @SettingId("sprite_effect") private final EnumValue<WorldSpriteEffects.Mode> spriteEffect = new EnumValue<>("targetEspSpriteEffect", WorldSpriteEffects.Mode.CLASSIC, WorldSpriteEffects.Mode.values()).visibleWhen(this::isSpriteMode);
    @SettingId("sprite_intensity") private final NumberValue<Float> spriteIntensity = new NumberValue<Float>("targetEspSpriteIntensity", 0.85f, 0.0f, 2.0f).visibleWhen(() -> isSpriteMode() && spriteEffect.get().usesShader());
    @SettingId(SETTING_RING_THICKNESS) private final NumberValue<Float> ringThickness =
            new NumberValue<Float>("targetEspRingThickness", 0.052f, 0.025f, 0.14f).visibleWhen(this::isRingMode);
    @SettingId(SETTING_RING_INTENSITY) private final NumberValue<Float> ringIntensity =
            new NumberValue<Float>("targetEspRingIntensity", 0.86f, 0.3f, 1.8f).visibleWhen(this::isRingMode);
    @SettingId(SETTING_RING_SPEED) private final NumberValue<Float> ringSpeed =
            new NumberValue<Float>("targetEspRingSpeed", 1.0f, 0.2f, 3.0f).visibleWhen(this::isRingMode);
    @SettingId(SETTING_ORBIT_DENSITY) private final NumberValue<Integer> orbitDensity =
            new NumberValue<Integer>("targetEspLayoutDensity", 180, 96, 256).visibleWhen(this::isOrbitMode);
    @SettingId(SETTING_ORBIT_SPEED) private final NumberValue<Float> orbitSpeed =
            new NumberValue<Float>("targetEspLayoutSpeed", 1.0f, 0.15f, 3.0f).visibleWhen(this::isOrbitMode);
    @SettingId(SETTING_ORBIT_SCALE) private final NumberValue<Float> orbitScale =
            new NumberValue<Float>("targetEspLayoutRadiusScale", 0.8f, 0.55f, 1.65f).visibleWhen(this::isOrbitMode);
    @SettingId(SETTING_CRYSTAL_HIT_RED) private final BooleanValue crystalHitRed =
            new BooleanValue("targetEspCrystalHitRed", true).visibleWhen(this::isCrystalsMode);
    @SettingId(SETTING_CRYSTAL_COUNT) private final NumberValue<Integer> crystalCount =
            new NumberValue<Integer>("targetEspCrystalCount", 9, 1, 14).visibleWhen(this::isCrystalsMode);
    @SettingId(SETTING_CRYSTAL_SIZE) private final NumberValue<Float> crystalSize =
            new NumberValue<Float>("targetEspCrystalSize", 1.0f, 0.35f, 2.5f).visibleWhen(this::isCrystalsMode);
    @SettingId(SETTING_CRYSTAL_ORBIT_RADIUS) private final NumberValue<Float> crystalOrbitRadius =
            new NumberValue<Float>("targetEspCrystalOrbitRadius", 1.0f, 0.45f, 2.4f).visibleWhen(this::isCrystalsMode);
    @SettingId("glow_ghosts") private final BooleanValue glowGhosts = new BooleanValue("targetEspGlowGhosts", true).visibleWhen(() -> isGhostMode() && !spriteEffect.get().usesShader());
    // Two exclusive crystal light distributions; zero intensity leaves the base faceted form.
    @SettingId(SETTING_CRYSTAL_FINISH) private final EnumValue<TargetCrystalGeometry.Finish> crystalFinish = new EnumValue<>("targetEspCrystalFinish", TargetCrystalGeometry.Finish.FRESNEL, TargetCrystalGeometry.Finish.values()).visibleWhen(this::isCrystalsMode);
    @SettingId(SETTING_CRYSTAL_FINISH_INTENSITY) private final NumberValue<Float> crystalFinishIntensity = new NumberValue<Float>("targetEspCrystalFinishIntensity", 1.0f, 0.0f, 2.0f).visibleWhen(this::isCrystalsMode);
    private final List<TargetCrystalGeometry.Instance> crystalList = new ArrayList<>();
    private LivingEntity target;
    private LivingEntity renderTarget;
    private float targetAlpha;
    private Entity lastCrystalTarget;
    private float crystalRotationAngle;
    private int crystalLayoutCount = -1;
    private float crystalLayoutRadius = Float.NaN;
    private static final int MAX_CAUSTIC_SEGMENTS = 72;
    private static final int MAX_CAUSTIC_POINTS = MAX_CAUSTIC_SEGMENTS + 1;
    private final float[] causticPointX = new float[MAX_CAUSTIC_POINTS];
    private final float[] causticPointY = new float[MAX_CAUSTIC_POINTS];
    private final float[] causticPointZ = new float[MAX_CAUSTIC_POINTS];
    private final float[] causticWidths = new float[MAX_CAUSTIC_POINTS];
    private final int[] causticColors = new int[MAX_CAUSTIC_POINTS];
    private final float[] causticLeftX = new float[MAX_CAUSTIC_POINTS];
    private final float[] causticLeftY = new float[MAX_CAUSTIC_POINTS];
    private final float[] causticLeftZ = new float[MAX_CAUSTIC_POINTS];
    private final float[] causticRightX = new float[MAX_CAUSTIC_POINTS];
    private final float[] causticRightY = new float[MAX_CAUSTIC_POINTS];
    private final float[] causticRightZ = new float[MAX_CAUSTIC_POINTS];
    private final float[] causticNormalX = new float[MAX_CAUSTIC_POINTS];
    private final float[] causticNormalY = new float[MAX_CAUSTIC_POINTS];
    private final float[] causticNormalZ = new float[MAX_CAUSTIC_POINTS];
    private final Vector3f ringNormalScratch = new Vector3f();
    private final Vector3f orbitPointScratch = new Vector3f();
    private final Vector3f ghostTangentScratch = new Vector3f();
    private final Vector3f ghostViewScratch = new Vector3f();
    private final Vector3f ghostSideScratch = new Vector3f();
    private final Vector3f ghostPreviousSideScratch = new Vector3f();
    private final Vector3f ghostOffsetScratch = new Vector3f();
    private final Vector3f ghostNormalScratch = new Vector3f();
    private final Vector3f ghostCameraRightScratch = new Vector3f();
    private final Vector3f ghostCameraUpScratch = new Vector3f();
    private final Vector3f ghostScaledRightScratch = new Vector3f();
    private final Vector3f ghostScaledUpScratch = new Vector3f();
    private final WorldSpriteEffects.Parameters spriteParamsScratch = new WorldSpriteEffects.Parameters();
    private final IntUnaryOperator targetPalette =
            index -> AnimatedRenderColors.scaleAlpha(getColorArgb(index), targetAlpha);

    private static void tickTargetEsp() {
        prevCircleStep = circleStep;
        circleStep += 0.15f;

        prevCaptureValue = captureValue;
        captureValue += captureSpeed * captureSpeedScale;
        if (captureSpeed > 25.0) captureFlipSpeed = true;
        if (captureSpeed < -25.0) captureFlipSpeed = false;
        captureSpeed = captureFlipSpeed
                ? captureSpeed - 0.5 * captureSpeedScale
                : captureSpeed + 0.5 * captureSpeedScale;
    }

    private static void setCaptureSpeedScale(float scale) {
        if (scale <= 0f) {
            captureSpeedScale = 0.05;
        } else {
            captureSpeedScale = scale;
        }
    }

    private void renderTargetRing(Renderer3D renderer,
                                  Entity target,
                                  float tickDelta,
                                  IntUnaryOperator palette) {
        if (renderer == null || target == null || palette == null) return;

        double cs = (prevCircleStep + (circleStep - prevCircleStep) * tickDelta) * ringSpeed.get();
        double previous = absSinAnimation(cs - 0.45f);
        double current = absSinAnimation(cs);
        Vec3 base = RenderMath.getLerpedPos(target, tickDelta);
        float previousY = (float) (base.y + previous * target.getBbHeight());
        float currentY = (float) (base.y + current * target.getBbHeight());
        float majorRadius = Math.max(0.34f, target.getBbWidth() * 0.88f);
        float minorRadius = Math.clamp(ringThickness.get(), 0.025f, 0.14f);
        float intensity = Math.max(0.1f, ringIntensity.get());
        float scanSpeed = Math.max(0.05f, ringSpeed.get());
        float time = (target.tickCount - 1 + tickDelta) / 20.0f;
        int majorSegments = 112;
        int tubeSegments = 10;

        MeshBuilder mesh = renderer.batch(
                WorldRenderPipelines.WORLD_TARGET_RING_DEPTH,
                Renderer3D.DepthMode.ENTITY_ONLY
        );
        if (mesh == null) return;

        appendTargetTorus(mesh, base, majorRadius, minorRadius, majorSegments, tubeSegments,
                previousY, currentY, time, 0.0f, scanSpeed, intensity, palette, 0, 1.0f);
        appendTargetTorus(mesh, base, majorRadius, minorRadius * 1.80f, majorSegments, tubeSegments,
                previousY, currentY, time, 1.0f, scanSpeed, intensity * 0.40f, palette, 18, 0.72f);
        appendTargetTorus(mesh, base, majorRadius * 1.025f, minorRadius * 0.82f, majorSegments, 8,
                previousY, previousY, time - 0.18f, 1.0f, scanSpeed, intensity * 0.30f, palette, 42, 0.46f);
    }

    static final class Torus {
        private Torus() {
        }

        static float radial(float majorRadius, float minorRadius, float cosB) {
            return majorRadius + minorRadius * cosB;
        }

        static float x(double baseX, float cosA, float radial) {
            return (float) baseX + cosA * radial;
        }

        static float y(float middleY, float sinB, float halfHeight) {
            return middleY + sinB * halfHeight;
        }

        static float z(double baseZ, float sinA, float radial) {
            return (float) baseZ + sinA * radial;
        }

        static void normal(Vector3f out, float cosA, float sinA, float cosB, float sinB, float verticalNormalScale) {
            out.set(cosA * cosB, sinB * verticalNormalScale, sinA * cosB).normalize();
        }
    }

    private void appendTargetTorus(MeshBuilder mesh,
                                          Vec3 base,
                                          float majorRadius,
                                          float minorRadius,
                                          int majorSegments,
                                          int tubeSegments,
                                          float previousY,
                                          float currentY,
                                          float time,
                                          float layer,
                                          float speed,
                                          float intensity,
                                          IntUnaryOperator palette,
                                          int phaseOffset,
                                          float layerAlpha) {
        float middleY = (previousY + currentY) * 0.5f;
        float halfHeight = Math.abs(currentY - previousY) * 0.5f + minorRadius;
        float alphaDirection = Math.clamp((currentY - previousY) / Math.max(0.12f, halfHeight * 1.5f), -1.0f, 1.0f);
        float maximumAlpha = 170.0f / 255.0f * layerAlpha;
        float verticalNormalScale = minorRadius / halfHeight;
        float baseX = (float) base.x;
        float baseZ = (float) base.z;
        Vector3f normal = ringNormalScratch;
        for (int i = 0; i < majorSegments; i++) {
            float u0 = i / (float) majorSegments;
            float u1 = (i + 1) / (float) majorSegments;
            float a0 = u0 * Mth.TWO_PI;
            float a1 = u1 * Mth.TWO_PI;
            float cosA0 = Mth.cos(a0);
            float sinA0 = Mth.sin(a0);
            float cosA1 = Mth.cos(a1);
            float sinA1 = Mth.sin(a1);
            int baseColor0 = palette.applyAsInt(Math.round(u0 * 360.0f) + phaseOffset);
            int baseColor1 = palette.applyAsInt(Math.round(u1 * 360.0f) + phaseOffset);

            for (int j = 0; j < tubeSegments; j++) {
                float v0 = j / (float) tubeSegments;
                float v1 = (j + 1) / (float) tubeSegments;
                float b0 = v0 * Mth.TWO_PI;
                float b1 = v1 * Mth.TWO_PI;
                float sinB0 = Mth.sin(b0);
                float cosB0 = Mth.cos(b0);
                float sinB1 = Mth.sin(b1);
                float cosB1 = Mth.cos(b1);
                float grad0 = 0.5f + 0.5f * alphaDirection * sinB0;
                float grad1 = 0.5f + 0.5f * alphaDirection * sinB1;
                int c00 = Opacity.apply(baseColor0, maximumAlpha * grad0);
                int c10 = Opacity.apply(baseColor1, maximumAlpha * grad0);
                int c11 = Opacity.apply(baseColor1, maximumAlpha * grad1);
                int c01 = Opacity.apply(baseColor0, maximumAlpha * grad1);

                float radial0 = Torus.radial(majorRadius, minorRadius, cosB0);
                float radial1 = Torus.radial(majorRadius, minorRadius, cosB1);
                float p00y = Torus.y(middleY, sinB0, halfHeight);
                float p11y = Torus.y(middleY, sinB1, halfHeight);

                mesh.ensureQuadCapacity();
                Torus.normal(normal, cosA0, sinA0, cosB0, sinB0, verticalNormalScale);
                int q0 = addRingVertex(mesh,
                        Torus.x(baseX, cosA0, radial0), p00y, Torus.z(baseZ, sinA0, radial0),
                        u0, v0, c00, time, layer, speed, intensity, normal.x, normal.y, normal.z);
                Torus.normal(normal, cosA1, sinA1, cosB0, sinB0, verticalNormalScale);
                int q1 = addRingVertex(mesh,
                        Torus.x(baseX, cosA1, radial0), p00y, Torus.z(baseZ, sinA1, radial0),
                        u1, v0, c10, time, layer, speed, intensity, normal.x, normal.y, normal.z);
                Torus.normal(normal, cosA1, sinA1, cosB1, sinB1, verticalNormalScale);
                int q2 = addRingVertex(mesh,
                        Torus.x(baseX, cosA1, radial1), p11y, Torus.z(baseZ, sinA1, radial1),
                        u1, v1, c11, time, layer, speed, intensity, normal.x, normal.y, normal.z);
                Torus.normal(normal, cosA0, sinA0, cosB1, sinB1, verticalNormalScale);
                int q3 = addRingVertex(mesh,
                        Torus.x(baseX, cosA0, radial1), p11y, Torus.z(baseZ, sinA0, radial1),
                        u0, v1, c01, time, layer, speed, intensity, normal.x, normal.y, normal.z);
                mesh.quad(q0, q1, q2, q3);
            }
        }
    }

    private static int addRingVertex(MeshBuilder mesh,
                                     float x,
                                     float y,
                                     float z,
                                     float u,
                                     float v,
                                     int argb,
                                     float time,
                                     float layer,
                                     float speed,
                                     float intensity,
                                     float normalX,
                                     float normalY,
                                     float normalZ) {
        mesh.vec3(x, y, z)
                .vec2(u, v)
                .colorArgb(argb)
                .vec4(time, layer, speed, intensity)
                .vec4(normalX, normalY, normalZ, layer);
        return mesh.next();
    }

    private void renderClassicGhosts(Renderer3D renderer, Entity target, float tickDelta,
                                     IntUnaryOperator palette) {
        if (renderer == null || target == null || palette == null) return;
        Renderer3D.DepthMode depthMode = Renderer3D.DepthMode.ENTITY_ONLY;
        WorldSpriteEffects.Mode material = spriteEffect.get();
        MeshBuilder mesh = !material.usesShader() && glowGhosts.get()
                ? renderer.batch(WorldRenderPipelines.WORLD_GLOW_SPRITE_DEPTH, depthMode)
                : renderer.batchTextured(WorldSpriteEffects.pipeline(
                        material, WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE_DEPTH, true),
                        TextureStorage.FIRE_FLY, depthMode);
        if (mesh == null) return;

        Vec3 base = RenderMath.getLerpedPos(target, tickDelta);
        WorldSpriteEffects.Parameters spriteParams = spriteParamsScratch;
        Vector3f cameraRight = ghostCameraRightScratch.set(1.0f, 0.0f, 0.0f).rotate(RenderState.cameraRotation);
        Vector3f cameraUp = ghostCameraUpScratch.set(0.0f, 1.0f, 0.0f).rotate(RenderState.cameraRotation);
        Vector3f scaledRight = ghostScaledRightScratch;
        Vector3f scaledUp = ghostScaledUpScratch;
        float age = target.tickCount - 1.0f + tickDelta;
        int length = espLength.get();
        mesh.ensureCapacity(3 * (length + 1) * 4, 3 * (length + 1) * 6);
        int factor = espFactor.get();
        float shaking = Math.max(0.01f, espShaking.get());
        float amplitude = espAmplitude.get();
        float effectIntensity = material.usesShader() ? spriteIntensity.get() : 0.0f;
        float targetWidth = target.getBbWidth();
        for (int j = 0; j < 3; j++) {
            for (int i = 0; i <= length; i++) {
                double radians = Math.toRadians((((float) i / 1.5f + age) * factor + j * 120.0f) % (factor * 360.0f));
                double wobble = Math.sin(Math.toRadians(age * 2.5f + i * (j + 1)) * amplitude) / shaking;
                float offset = i / (float) length;
                int tint = Opacity.apply(palette.applyAsInt((int) (180.0f * offset)), offset);
                float size = Math.max(0.24f * offset, 0.2f);
                spriteParams.configure(material, age / 20.0f,
                        j * 2.094f + i * 0.37f, effectIntensity, true);
                scaledRight.set(cameraRight).mul(size);
                scaledUp.set(cameraUp).mul(size);
                addBillboardVertices(mesh,
                        base.x + Math.cos(radians) * targetWidth,
                        base.y + 1.0 + wobble,
                        base.z + Math.sin(radians) * targetWidth,
                        scaledRight, scaledUp, tint, tint, tint, tint, spriteParams);
            }
        }
    }

    private void renderCaustics(Renderer3D renderer,
                              int length, int factor, float amplitude,
                              Entity target, float tickDelta, IntUnaryOperator palette) {
        if (renderer == null || target == null || palette == null || RenderState.cameraPos == null) return;

        Vec3 base = RenderMath.getLerpedPos(target, tickDelta);
        float height = Math.max(0.9f, target.getBbHeight());
        float radius = Math.max(0.34f, target.getBbWidth() * 0.82f);
        float time = (target.tickCount - 1 + tickDelta) / 20.0f;
        float intensity = Math.clamp(0.78f + amplitude * 0.055f, 0.72f, 1.28f);

        Renderer3D.DepthMode depthMode = Renderer3D.DepthMode.ENTITY_ONLY;
        MeshBuilder mesh = renderer.batch(WorldRenderPipelines.WORLD_TARGET_GHOST_DEPTH, depthMode);
        if (mesh == null) return;

        int blades = Math.clamp(3 + factor / 4, 4, 7);
        int segments = Math.clamp(16 + length * 2, 28, MAX_CAUSTIC_SEGMENTS);
        int count = segments + 1;
        float baseX = (float) base.x;
        float baseY = (float) base.y;
        float baseZ = (float) base.z;
        for (int blade = 0; blade < blades; blade++) {
            float phase = blade / (float) blades * Mth.TWO_PI;
            for (int i = 0; i < count; i++) {
                float u = i / (float) segments;
                float fade = (float) Math.pow(Math.sin(Math.PI * u), 0.62);
                float y = baseY + 0.06f + u * height;
                float arch = Mth.sin(u * (float) Math.PI);
                float angle = phase + time * 0.28f + u * Mth.TWO_PI * 0.12f;
                float radial = radius * (0.76f + arch * 0.30f);
                causticPointX[i] = baseX + Mth.cos(angle) * radial;
                causticPointY[i] = y;
                causticPointZ[i] = baseZ + Mth.sin(angle) * radial;
                causticWidths[i] = radius * (0.14f + 0.10f * fade);
                causticColors[i] = palette.applyAsInt(blade * 37 + Math.round(u * 90.0f));
            }
            appendGhostRibbon(mesh, count, time, 0.0f, intensity, blade / (float) blades);
        }
    }

    private void appendGhostRibbon(MeshBuilder mesh,
                                   int count,
                                   float time,
                                   float motion,
                                   float intensity,
                                   float pathId) {
        if (count < 2) return;
        float cameraX = (float) RenderState.cameraPos.x;
        float cameraY = (float) RenderState.cameraPos.y;
        float cameraZ = (float) RenderState.cameraPos.z;
        Vector3f tangent = ghostTangentScratch;
        Vector3f view = ghostViewScratch;
        Vector3f side = ghostSideScratch;
        Vector3f previousSide = ghostPreviousSideScratch;
        Vector3f offset = ghostOffsetScratch;
        Vector3f normal = ghostNormalScratch;
        boolean hasPreviousSide = false;
        for (int i = 0; i < count; i++) {
            int beforeIndex = Math.max(0, i - 1);
            int afterIndex = Math.min(count - 1, i + 1);
            tangent.set(
                    causticPointX[afterIndex] - causticPointX[beforeIndex],
                    causticPointY[afterIndex] - causticPointY[beforeIndex],
                    causticPointZ[afterIndex] - causticPointZ[beforeIndex]
            );
            if (tangent.lengthSquared() < 1.0e-8f) tangent.set(0.0f, 1.0f, 0.0f); else tangent.normalize();
            view.set(
                    cameraX - causticPointX[i],
                    cameraY - causticPointY[i],
                    cameraZ - causticPointZ[i]
            );
            if (view.lengthSquared() < 1.0e-8f) view.set(0.0f, 0.0f, 1.0f); else view.normalize();
            side.set(tangent).cross(view);
            if (side.lengthSquared() < 1.0e-8f) side.set(1.0f, 0.0f, 0.0f); else side.normalize();
            if (hasPreviousSide && side.dot(previousSide) < 0.0f) side.negate();
            previousSide.set(side);
            hasPreviousSide = true;
            offset.set(side).mul(causticWidths[i]);
            causticLeftX[i] = causticPointX[i] - offset.x;
            causticLeftY[i] = causticPointY[i] - offset.y;
            causticLeftZ[i] = causticPointZ[i] - offset.z;
            causticRightX[i] = causticPointX[i] + offset.x;
            causticRightY[i] = causticPointY[i] + offset.y;
            causticRightZ[i] = causticPointZ[i] + offset.z;
            normal.set(side).cross(tangent).normalize();
            causticNormalX[i] = normal.x;
            causticNormalY[i] = normal.y;
            causticNormalZ[i] = normal.z;
        }

        for (int i = 0; i < count - 1; i++) {
            float u0 = i / (float) (count - 1);
            float u1 = (i + 1) / (float) (count - 1);
            mesh.ensureQuadCapacity();
            int v0 = addGhostVertex(mesh,
                    causticLeftX[i], causticLeftY[i], causticLeftZ[i],
                    u0, 0.0f, causticColors[i], time, 0.0f, motion, intensity,
                    causticNormalX[i], causticNormalY[i], causticNormalZ[i], pathId);
            int v1 = addGhostVertex(mesh,
                    causticLeftX[i + 1], causticLeftY[i + 1], causticLeftZ[i + 1],
                    u1, 0.0f, causticColors[i + 1], time, 0.0f, motion, intensity,
                    causticNormalX[i + 1], causticNormalY[i + 1], causticNormalZ[i + 1], pathId);
            int v2 = addGhostVertex(mesh,
                    causticRightX[i + 1], causticRightY[i + 1], causticRightZ[i + 1],
                    u1, 1.0f, causticColors[i + 1], time, 0.0f, motion, intensity,
                    causticNormalX[i + 1], causticNormalY[i + 1], causticNormalZ[i + 1], pathId);
            int v3 = addGhostVertex(mesh,
                    causticRightX[i], causticRightY[i], causticRightZ[i],
                    u0, 1.0f, causticColors[i], time, 0.0f, motion, intensity,
                    causticNormalX[i], causticNormalY[i], causticNormalZ[i], pathId);
            mesh.quad(v0, v1, v2, v3);
        }
    }

    private static int addGhostVertex(MeshBuilder mesh,
                                      float x,
                                      float y,
                                      float z,
                                      float u,
                                      float v,
                                      int argb,
                                      float time,
                                      float layer,
                                      float motion,
                                      float intensity,
                                      float normalX,
                                      float normalY,
                                      float normalZ,
                                      float pathId) {
        mesh.vec3(x, y, z)
                .vec2(u, v)
                .colorArgb(argb)
                .vec4(time, layer, motion, intensity)
                .vec4(normalX, normalY, normalZ, pathId);
        return mesh.next();
    }

    private void renderCaptureMark(Renderer3D renderer,
                                   Entity target,
                                   float tickDelta,
                                   IntUnaryOperator palette) {
        if (renderer == null || target == null || palette == null) return;
        Vec3 pos = RenderMath.getLerpedPos(target, tickDelta);
        double cx = pos.x;
        double cy = pos.y + target.getEyeHeight(target.getPose()) / 2f;
        double cz = pos.z;
        float angle = interpolateFloat((float) prevCaptureValue, (float) captureValue, tickDelta);
        float time = (target.tickCount - 1 + tickDelta) / 20.0f;

        float pulse = capturePulse.get()
                ? 0.5f + 0.5f * Mth.sin(time * Math.max(0.05f, capturePulseSpeed.get()) * 3.64f)
                : 0.0f;
        float size = 0.75f * (capturePulse.get() ? 0.985f + pulse * 0.030f : 1.0f);
        float haloLift = captureHalo.get()
                ? Math.clamp(captureHaloIntensity.get() * (0.055f + pulse * 0.018f), 0.0f, 0.16f)
                : 0.0f;
        float alphaGain = capturePulse.get() ? 0.90f + pulse * 0.10f : 1.0f;

        Renderer3D.DepthMode depthMode = Renderer3D.DepthMode.NONE;
        WorldSpriteEffects.Mode material = spriteEffect.get();
        var capturePipeline = WorldSpriteEffects.pipeline(
                material, WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE, false);

        // A single selected texture enters the existing sprite batch. No additional
        Identifier texture = switch (captureTexture.get()) {
            case "capture2" -> TextureStorage.CAPTURE_MARKS[1];
            case "capture3" -> TextureStorage.CAPTURE_MARKS[2];
            case "capture4" -> TextureStorage.CAPTURE_MARKS[3];
            default -> TextureStorage.CAPTURE_MARKS[0];
        };
        MeshBuilder markMesh = renderer.batchTextured(capturePipeline, texture, depthMode);
        if (markMesh != null) {
            WorldSpriteEffects.Parameters spriteParams = spriteParamsScratch
                    .configure(material, time, target.getId() * 0.13f, spriteIntensity.get(), true);
            final float lift = haloLift;
            final float gain = alphaGain;
            IntUnaryOperator markPalette = index -> {
                int c = palette.applyAsInt(index);
                if (lift > 0.0001f) {
                    c = AnimatedRenderColors.mixArgb(c, (c & 0xFF000000) | 0x00FFFFFF, lift);
                }
                return AnimatedRenderColors.scaleAlpha(c, gain);
            };
            addRotatedBillboard(markMesh, cx, cy, cz, size, angle, markPalette,
                    spriteParams);
        }
    }

    private static void addRotatedBillboard(MeshBuilder mesh, double cx, double cy, double cz,
                                            float size, float angle, IntUnaryOperator palette,
                                            WorldSpriteEffects.Parameters spriteParams) {
        Quaternionf camRot = RenderState.cameraRotation;
        Vector3f right = new Vector3f(1, 0, 0).rotate(camRot);
        Vector3f up = new Vector3f(0, 1, 0).rotate(camRot);

        Vector3f r = new Vector3f(right).mul(size);
        Vector3f u = new Vector3f(up).mul(size);

        float sin = Mth.sin((float) Math.toRadians(angle));
        float cos = Mth.cos((float) Math.toRadians(angle));

        Vector3f rRot = new Vector3f(r).mul(cos).fma(sin, u);
        Vector3f uRot = new Vector3f(u).mul(cos).fma(-sin, r);

        addBillboardVertices(mesh, cx, cy, cz, rRot, uRot,
                palette.applyAsInt(90),
                palette.applyAsInt(0),
                palette.applyAsInt(180),
                palette.applyAsInt(270),
                spriteParams);
    }

    private static void addBillboardVertices(MeshBuilder mesh, double cx, double cy, double cz,
                                             Vector3f right, Vector3f up,
                                             int c1, int c2, int c3, int c4,
                                             WorldSpriteEffects.Parameters spriteParams) {
        double p1x = cx - right.x() - up.x();
        double p1y = cy - right.y() - up.y();
        double p1z = cz - right.z() - up.z();
        double p2x = cx + right.x() - up.x();
        double p2y = cy + right.y() - up.y();
        double p2z = cz + right.z() - up.z();
        double p3x = cx + right.x() + up.x();
        double p3y = cy + right.y() + up.y();
        double p3z = cz + right.z() + up.z();
        double p4x = cx - right.x() + up.x();
        double p4y = cy - right.y() + up.y();
        double p4z = cz - right.z() + up.z();

        mesh.ensureQuadCapacity();
        int i1 = WorldSpriteEffects.vertex(mesh, p1x, p1y, p1z, 0, 1, c1,
                spriteParams);
        int i2 = WorldSpriteEffects.vertex(mesh, p2x, p2y, p2z, 1, 1, c2,
                spriteParams);
        int i3 = WorldSpriteEffects.vertex(mesh, p3x, p3y, p3z, 1, 0, c3,
                spriteParams);
        int i4 = WorldSpriteEffects.vertex(mesh, p4x, p4y, p4z, 0, 0, c4,
                spriteParams);
        mesh.quad(i1, i2, i3, i4);
    }

    private static int shadeArgb(int argb, float rgbScale, float alphaScale) {
        float s = Math.clamp(rgbScale, 0.0f, 1.0f);
        int a = Math.clamp(Math.round(((argb >>> 24) & 0xFF) * Math.clamp(alphaScale, 0.0f, 1.0f)), 0, 255);
        int r = Math.clamp(Math.round(((argb >>> 16) & 0xFF) * s), 0, 255);
        int g = Math.clamp(Math.round(((argb >>> 8) & 0xFF) * s), 0, 255);
        int b = Math.clamp(Math.round((argb & 0xFF) * s), 0, 255);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    static final class Opacity {
        private Opacity() {
        }

        static int apply(int argb, float opacity) {
            opacity = Math.min(1f, Math.max(0f, opacity));
            int baseA = (argb >>> 24) & 0xFF;
            int a = Math.clamp((int) (baseA * opacity), 0, 255);
            return (a << 24) | (argb & 0x00FFFFFF);
        }
    }

    private static int addVertex(MeshBuilder mesh, double x, double y, double z, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        mesh.vec3(x, y, z).color(r, g, b, a);
        return mesh.next();
    }

    private static int addVertex(MeshBuilder mesh, double x, double y, double z, double u, double v, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        mesh.vec3(x, y, z).vec2(u, v).color(r, g, b, a);
        return mesh.next();
    }

    private static double absSinAnimation(double input) {
        return Math.abs(1 + Math.sin(input)) / 2;
    }

    private static double interpolate(double oldValue, double newValue, double interpolationValue) {
        return (oldValue + (newValue - oldValue) * interpolationValue);
    }

    private static float interpolateFloat(float oldValue, float newValue, double interpolationValue) {
        return (float) interpolate(oldValue, newValue, interpolationValue);
    }

    @Override
    public void onDisable() {
        target = null;
        renderTarget = null;
        targetAlpha = 0.0f;
        crystalList.clear();
        lastCrystalTarget = null;
        WorldOrbitGravity.clear();
    }

    @Override
    public void onTick() {
        if (!isEnabled() || mc.level == null) {
            target = null;
            updateRenderTarget(null);
            crystalList.clear();
            lastCrystalTarget = null;
            return;
        }
        target = TargetingUtil.resolveManagedTarget(crosshairTargets.get(), playersOnly.get());
        updateRenderTarget(target);
        if (renderTarget == null) {
            crystalList.clear();
            lastCrystalTarget = null;
        }

        setCaptureSpeedScale(isCaptureMarkMode() ? captureSpinSpeed.get() : 1.0f);

        if (renderTarget != null && targetAlpha > 0.0f) {
            tickTargetEsp();
        }
    }

    @Override
    public void prepareWorldEffects(float tickDelta) {
        if (!isEnabled() || renderTarget == null || targetAlpha <= 0.01f) return;
        Renderer3D.CullOptions cull = resolveCullOptions(renderTarget);
        if (!Renderer3D.Culling.shouldRender(renderTarget, tickDelta, cull)) return;

        if ("orbit".equals(espMode.get())) {
            prepareOrbitGravity(tickDelta);
        }
    }

    private void prepareOrbitGravity(float tickDelta) {
        float time = (renderTarget.tickCount - 1 + tickDelta) / 20.0f;
        Vec3 center = RenderMath.getLerpedPos(renderTarget, tickDelta)
                .add(0.0, renderTarget.getBbHeight() * 0.52, 0.0);
        float horizon = Math.max(0.24f,
                Math.max(renderTarget.getBbWidth() * 0.46f, renderTarget.getBbHeight() * 0.16f))
                * Math.max(0.55f, orbitScale.get());
        int tint = AnimatedRenderColors.scaleAlpha(getColorArgb(42), targetAlpha);

        WorldOrbitGravity.submit(
                center,
                horizon,
                horizon * 2.85f,
                Math.clamp(targetAlpha * (1.08f + orbitSpeed.get() * 0.05f), 0.0f, 1.25f),
                time * Math.max(0.15f, orbitSpeed.get()),
                tint,
                false
        );
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || renderTarget == null || targetAlpha <= 0.001f) return;
        Renderer3D.CullOptions cull = resolveCullOptions(renderTarget);
        if (!Renderer3D.Culling.shouldRender(renderTarget, tickDelta, cull)) return;

        IntUnaryOperator palette = targetPalette;

        String mode = espMode.get();
        if ("ring".equals(mode)) {
            renderTargetRing(renderer, renderTarget, tickDelta, palette);
        } else if ("ghosts".equals(mode)) {
            renderClassicGhosts(renderer, renderTarget, tickDelta, palette);
        } else if ("caustics".equals(mode)) {
            renderCaustics(
                    renderer,
                    espLength.get(),
                    espFactor.get(),
                    espAmplitude.get(),
                    renderTarget,
                    tickDelta,
                    palette
            );
        } else if ("capture_mark".equals(mode)) {
            renderCaptureMark(renderer, renderTarget, tickDelta, palette);
        } else if ("crystals".equals(mode)) {
            renderCrystals(renderer, renderTarget, tickDelta);
        } else if ("orbit".equals(mode)) {
            renderOrbitRibbons(renderer, renderTarget, tickDelta, palette);
        }
    }

    private void updateRenderTarget(LivingEntity next) {
        float dt = Math.max(FastFps.frameTiming().frameDeltaSeconds(), ALPHA_TICK_DT);
        float speed = alphaAnimationSpeed.get();
        if (next != null) {
            if (renderTarget == null) {
                renderTarget = next;
                targetAlpha = ScalarInterpolation.snapWithinIeee(
                        ScalarInterpolation.stepByRateIeee(targetAlpha, 1.0f, dt, speed),
                        1.0f,
                        ALPHA_SNAP_EPSILON
                );
                return;
            }
            if (renderTarget != next) {
                renderTarget = next;
                targetAlpha = 1.0f;
                crystalList.clear();
                lastCrystalTarget = null;
                return;
            }
            targetAlpha = ScalarInterpolation.snapWithinIeee(
                    ScalarInterpolation.stepByRateIeee(targetAlpha, 1.0f, dt, speed),
                    1.0f,
                    ALPHA_SNAP_EPSILON
            );
            return;
        }

        targetAlpha = ScalarInterpolation.snapWithinIeee(
                ScalarInterpolation.stepByRateIeee(targetAlpha, 0.0f, dt, speed),
                0.0f,
                ALPHA_SNAP_EPSILON
        );
        if (targetAlpha <= 0.0f) {
            renderTarget = null;
            crystalList.clear();
            lastCrystalTarget = null;
        }
    }

    private Renderer3D.CullOptions resolveCullOptions(LivingEntity target) {
        if (target == null || mc.player == null) {
            return Renderer3D.CullOptions.SMART_TARGET;
        }
        // Allow rendering through walls if the current target is already selected,
        // so raycast-based targeting doesn't get culled by line-of-sight checks.
        if (!mc.player.hasLineOfSight(target)) {
            return Renderer3D.CullOptions.FRUSTUM_LOOK;
        }
        return Renderer3D.CullOptions.SMART_TARGET;
    }

    private Vec3 obtainEntityLerpedPos(Entity e, float f) {
        try {
            return e.getPosition(f);
        } catch (NoSuchMethodError ex) {
            if (e instanceof IEntity access) {
                Vec3 last = access.get$InstantRenderPos();
                return last.lerp(e.position(), f);
            }
            return e.position();
        }
    }

    private void renderOrbitRibbons(Renderer3D renderer,
                                    LivingEntity target,
                                    float tickDelta,
                                    IntUnaryOperator palette) {
        if (renderer == null || target == null || palette == null) return;

        int segments = Math.clamp(88 + orbitDensity.get() / 2, 104, 192);
        float time = (target.tickCount - 1 + tickDelta) / 20.0f;
        float speed = Math.max(0.05f, orbitSpeed.get());
        float scale = Math.max(0.55f, orbitScale.get());
        float horizon = Math.max(0.24f, Math.max(target.getBbWidth() * 0.46f, target.getBbHeight() * 0.16f)) * scale;
        float diskOuter = horizon * 3.05f;
        float diskInner = horizon * 1.46f;
        Vec3 center = RenderMath.getLerpedPos(target, tickDelta).add(0.0, target.getBbHeight() * 0.52, 0.0);

        MeshBuilder disk = renderer.batch(
                WorldRenderPipelines.WORLD_TARGET_ORBIT_DEPTH,
                Renderer3D.DepthMode.ENTITY_ONLY
        );
        if (disk == null) return;

        Quaternionf diskRotation = new Quaternionf()
                .rotateY(time * speed * 0.16f)
                .rotateX((float) Math.toRadians(18.0))
                .rotateZ((float) Math.toRadians(-8.0));
        Vector3f normal = new Vector3f(0.0f, 1.0f, 0.0f).rotate(diskRotation).normalize();
        appendAccretionDisk(disk, center, diskRotation, diskInner, diskOuter, segments, time, speed, 0, normal, palette, 0.92f);

    }

    private void appendAccretionDisk(MeshBuilder mesh,
                                            Vec3 center,
                                            Quaternionf rotation,
                                            float innerRadius,
                                            float outerRadius,
                                            int segments,
                                            float time,
                                            float speed,
                                            int track,
                                            Vector3f normal,
                                            IntUnaryOperator palette,
                                            float alphaScale) {
        Vector3f point = orbitPointScratch;
        for (int i = 0; i < segments; i++) {
            float u0 = i / (float) segments;
            float u1 = (i + 1) / (float) segments;
            float a0 = u0 * Mth.TWO_PI;
            float a1 = u1 * Mth.TWO_PI;

            int phase0 = Math.round(u0 * 360.0f);
            int phase1 = Math.round(u1 * 360.0f);
            int color0 = Opacity.apply(palette.applyAsInt(phase0), alphaScale);
            int color1 = Opacity.apply(palette.applyAsInt(phase1), alphaScale);

            mesh.ensureQuadCapacity();
            orbitDiskPoint(point, rotation, innerRadius, a0, center);
            int v0 = addOrbitVertex(mesh, point.x, point.y, point.z, u0, 0.0f, color0, time, track, speed, normal);
            orbitDiskPoint(point, rotation, innerRadius, a1, center);
            int v1 = addOrbitVertex(mesh, point.x, point.y, point.z, u1, 0.0f, color1, time, track, speed, normal);
            orbitDiskPoint(point, rotation, outerRadius, a1, center);
            int v2 = addOrbitVertex(mesh, point.x, point.y, point.z, u1, 1.0f, color1, time, track, speed, normal);
            orbitDiskPoint(point, rotation, outerRadius, a0, center);
            int v3 = addOrbitVertex(mesh, point.x, point.y, point.z, u0, 1.0f, color0, time, track, speed, normal);
            mesh.quad(v0, v1, v2, v3);
        }
    }

    private static Vector3f orbitDiskPoint(Vector3f out, Quaternionf rotation, float radius, float angle, Vec3 center) {
        out.set(Mth.cos(angle) * radius, 0.0f, Mth.sin(angle) * radius).rotate(rotation);
        out.add((float) center.x, (float) center.y, (float) center.z);
        return out;
    }

    private static void appendUvSphere(MeshBuilder mesh, Vec3 center, float radius, int lonSegments, int latSegments, int argb) {
        for (int lat = 0; lat < latSegments; lat++) {
            float v0 = lat / (float) latSegments;
            float v1 = (lat + 1) / (float) latSegments;
            float phi0 = (v0 - 0.5f) * (float) Math.PI;
            float phi1 = (v1 - 0.5f) * (float) Math.PI;
            float c0 = Mth.cos(phi0);
            float c1 = Mth.cos(phi1);
            float s0 = Mth.sin(phi0);
            float s1 = Mth.sin(phi1);
            for (int lon = 0; lon < lonSegments; lon++) {
                float u0 = lon / (float) lonSegments;
                float u1 = (lon + 1) / (float) lonSegments;
                float a0 = u0 * Mth.TWO_PI;
                float a1 = u1 * Mth.TWO_PI;
                Vector3f p00 = new Vector3f(
                        (float) center.x + Mth.cos(a0) * c0 * radius,
                        (float) center.y + s0 * radius,
                        (float) center.z + Mth.sin(a0) * c0 * radius
                );
                Vector3f p10 = new Vector3f(
                        (float) center.x + Mth.cos(a1) * c0 * radius,
                        (float) center.y + s0 * radius,
                        (float) center.z + Mth.sin(a1) * c0 * radius
                );
                Vector3f p11 = new Vector3f(
                        (float) center.x + Mth.cos(a1) * c1 * radius,
                        (float) center.y + s1 * radius,
                        (float) center.z + Mth.sin(a1) * c1 * radius
                );
                Vector3f p01 = new Vector3f(
                        (float) center.x + Mth.cos(a0) * c1 * radius,
                        (float) center.y + s1 * radius,
                        (float) center.z + Mth.sin(a0) * c1 * radius
                );
                mesh.ensureQuadCapacity();
                int q0 = addVertex(mesh, p00.x, p00.y, p00.z, argb);
                int q1 = addVertex(mesh, p10.x, p10.y, p10.z, argb);
                int q2 = addVertex(mesh, p11.x, p11.y, p11.z, argb);
                int q3 = addVertex(mesh, p01.x, p01.y, p01.z, argb);
                mesh.quad(q0, q1, q2, q3);
            }
        }
    }

    private static int addOrbitVertex(MeshBuilder mesh,
                                      float x,
                                      float y,
                                      float z,
                                      float u,
                                      float v,
                                      int argb,
                                      float time,
                                      int track,
                                      float speed,
                                      Vector3f normal) {
        mesh.vec3(x, y, z)
                .vec2(u, v)
                .colorArgb(argb)
                .vec4(time, track, speed, 1.0f)
                .vec4(normal.x, normal.y, normal.z, track);
        return mesh.next();
    }

    private void renderCrystals(Renderer3D renderer, LivingEntity target, float tickDelta) {
        if (renderer == null || target == null) return;
        if (crystalLayoutChanged(target)) {
            createCrystals(target);
            lastCrystalTarget = target;
        }
        if (crystalList.isEmpty()) return;

        crystalRotationAngle = ((target.tickCount - 1 + tickDelta) * 2.5f) % 360.0f;
        float orbitYawRad = (float) Math.toRadians(crystalRotationAngle);
        float red = crystalHitRed.get()
                ? Math.clamp((target.hurtTime - tickDelta) / 20.0f, 0.0f, 1.0f)
                : 0.0f;
        float time = (target.tickCount - 1 + tickDelta) / 20.0f;

        Renderer3D.DepthMode depthMode = Renderer3D.DepthMode.ENTITY_ONLY;
        Vec3 targetPos = obtainEntityLerpedPos(target, tickDelta);
        Vec3 cameraPos = RenderState.cameraPos != null
                ? RenderState.cameraPos
                : targetPos.add(0.0, 0.0, -1.0);
        TargetCrystalGeometry.Finish finish = crystalFinish.get();
        float intensity = finish.resolveIntensity(crystalFinishIntensity.get());
        float scale = crystalSize.get();
        TargetCrystalGeometry.Layers layers = TargetCrystalGeometry.layers(finish, crystalFinishIntensity.get());

        if (layers.halo()) {
            MeshBuilder haloMesh = renderer.batch(WorldRenderPipelines.WORLD_TARGET_CRYSTAL_HALO_DEPTH, depthMode);
            if (haloMesh != null) {
                haloMesh.ensureCapacity(crystalList.size() * TargetCrystalGeometry.HALO_VERTICES_PER_CRYSTAL,
                        crystalList.size() * TargetCrystalGeometry.HALO_INDICES_PER_CRYSTAL);
                float haloOpacity = TargetCrystalGeometry.haloOpacity(intensity);
                for (int i = 0; i < crystalList.size(); i++) {
                    TargetCrystalGeometry.Instance crystal = crystalList.get(i);
                    int haloColor = Opacity.apply(getCrystalColor(i * 8, red), haloOpacity);
                    TargetCrystalGeometry.appendHaloBillboard(
                            haloMesh,
                            crystal.worldCenter(targetPos, orbitYawRad),
                            crystal.worldAxis(orbitYawRad, time),
                            crystal.haloAxisHalfExtent(scale, time),
                            crystal.haloCrossHalfExtent(scale, time),
                            cameraPos,
                            haloColor
                    );
                }
            }
        }

        MeshBuilder crystalMesh = renderer.batch(
                WorldRenderPipelines.WORLD_TARGET_CRYSTAL_DEPTH,
                depthMode
        );
        if (crystalMesh == null) return;
        crystalMesh.ensureCapacity(crystalList.size() * TargetCrystalGeometry.VERTICES_PER_CRYSTAL,
                crystalList.size() * TargetCrystalGeometry.INDICES_PER_CRYSTAL);
        for (int i = 0; i < crystalList.size(); i++) {
            TargetCrystalGeometry.Instance crystal = crystalList.get(i);
            int baseColor = getCrystalColor(i * 8, red);
            TargetCrystalGeometry.appendMaterialGeometry(crystalMesh, targetPos, crystal, orbitYawRad,
                    baseColor, time, i, red, scale, finish, intensity);
        }

        if (layers.edges()) {
            MeshBuilder edgeMesh = renderer.batch(WorldRenderPipelines.WORLD_TARGET_CRYSTAL_EDGE_DEPTH, depthMode);
            if (edgeMesh != null) {
                edgeMesh.ensureCapacity(crystalList.size() * TargetCrystalGeometry.EDGE_VERTICES_PER_CRYSTAL,
                        crystalList.size() * TargetCrystalGeometry.EDGE_INDICES_PER_CRYSTAL);
                float projectionYScale = RenderState.worldProjection.m11();
                int viewportHeight = renderViewportHeight();
                for (int i = 0; i < crystalList.size(); i++) {
                    TargetCrystalGeometry.Instance crystal = crystalList.get(i);
                    int baseColor = getCrystalColor(i * 8, red);
                    TargetCrystalGeometry.appendEdgeRibbons(edgeMesh, targetPos, crystal, orbitYawRad,
                            time, scale, cameraPos, baseColor, red, finish, intensity,
                            projectionYScale, viewportHeight);
                }
            }
        }
    }

    private int renderViewportHeight() {
        if (mc != null && mc.gameRenderer != null) {
            var target = mc.gameRenderer.mainRenderTarget();
            if (target != null && target.height > 0) return target.height;
            if (mc.getWindow() != null) return Math.max(1, mc.getWindow().getHeight());
        }
        return 1080;
    }

    private int getCrystalColor(int index, float redFactor) {
        int baseArgb = getColorArgb(index);
        int out;
        if (redFactor <= 0.0f) {
            out = baseArgb;
        } else {
            int redArgb = (baseArgb & 0xFF000000) | 0x00FF0000;
            out = AnimatedRenderColors.mixArgb(baseArgb, redArgb, redFactor);
        }
        return AnimatedRenderColors.scaleAlpha(out, targetAlpha);
    }

    private void createCrystals(Entity target) {
        crystalList.clear();
        if (target == null) return;
        int count = crystalCount.get();
        float radiusScale = crystalOrbitRadius.get();
        crystalLayoutCount = count;
        crystalLayoutRadius = radiusScale;
        for (TargetCrystalGeometry.Placement placement
                : TargetCrystalGeometry.layout(count, radiusScale, target.getBbWidth(), target.getBbHeight())) {
            crystalList.add(new TargetCrystalGeometry.Instance(
                    placement.position(), placement.rotation(), placement.sizeScale(), placement.phase()));
        }
    }

    private boolean crystalLayoutChanged(Entity target) {
        return crystalList.isEmpty()
                || TargetCrystalGeometry.layoutChanged(lastCrystalTarget, target, crystalLayoutCount,
                crystalCount.get(), crystalLayoutRadius, crystalOrbitRadius.get());
    }

    private boolean isGhostMode() {
        return "ghosts".equals(espMode.get());
    }

    private boolean isSpriteMode() {
        return isGhostMode() || isCaptureMarkMode();
    }

    private boolean isGhostOrCausticsMode() {
        return isGhostMode() || "caustics".equals(espMode.get());
    }

    private boolean isCaptureMarkMode() {
        return "capture_mark".equals(espMode.get());
    }

    private boolean isRingMode() {
        return "ring".equals(espMode.get());
    }

    private boolean isCrystalsMode() {
        return "crystals".equals(espMode.get());
    }

    @Override
    public boolean requiresEntityOnlyDepthCapture() {
        return isEnabled() && (isCrystalsMode() || isGhostOrCausticsMode()
                || isOrbitMode() || isRingMode());
    }

    private boolean isOrbitMode() {
        return "orbit".equals(espMode.get());
    }

    private boolean usesSecondaryColor() {
        return AnimatedRenderColors.usesSecondary(animatedColorMode());
    }

    private int getColorArgb(int count) {
        int phase = colorPhase.get() + Math.round(count * colorSpread.get() / 90.0f);
        int animated = AnimatedRenderColors.resolve(
                animatedColorMode(),
                colorSpeed.get(),
                phase,
                colorValue.getArgb(),
                colorValue2.getArgb(),
                true
        );
        if (!useRelationColors.get() || renderTarget == null) {
            return animated;
        }

        int relation = relationColor(renderTarget, animated);
        relation = AnimatedRenderColors.withAlpha(relation, (animated >>> 24) & 0xFF);
        return AnimatedRenderColors.mixArgb(animated, relation, relationColorMix.get());
    }

    private int relationColor(LivingEntity entity, int fallback) {
        if (entity instanceof Player player) {
            return CategoryService.getColor(player);
        }
        String name = entity.getName() != null ? entity.getName().getString() : null;
        if (name == null || name.isBlank()) {
            return fallback;
        }
        return CategoryService.getColor(name);
    }

    private AnimatedRenderColors.Mode animatedColorMode() {
        return switch (colorMode.get()) {
            case "Rainbow" -> AnimatedRenderColors.Mode.RAINBOW;
            case "LightRainbow" -> AnimatedRenderColors.Mode.LIGHT_RAINBOW;
            case "Sky" -> AnimatedRenderColors.Mode.SKY;
            case "Fade" -> AnimatedRenderColors.Mode.FADE;
            case "DoubleColor" -> AnimatedRenderColors.Mode.DOUBLE_COLOR;
            case "Analogous" -> AnimatedRenderColors.Mode.ANALOGOUS;
            case "Theme" -> AnimatedRenderColors.Mode.THEME;
            default -> AnimatedRenderColors.Mode.STATIC;
        };
    }

}
