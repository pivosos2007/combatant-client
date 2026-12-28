/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import combatant.client.config.CommonSetting;

import combatant.client.config.values.*;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.render.effects.particle.AmbientParticleField;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.theme.Theme;
import combatant.client.render.effects.mask.WorldPostProcessMasks;
import combatant.client.render.effects.particle.ParticleKinematics;
import combatant.client.render.effects.particle.ParticleSimulationProfile;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.TextureStorage;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.render.engine.color.ColorBlendMode;
import combatant.client.render.engine.color.ColorEffects;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.uniform.impl.TextureTintUniforms;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntUnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;
import org.joml.Vector3f;

@ModuleInfo(
        id = "worldparticles",
        displayName = "WorldParticles",
        category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.worldparticles.description")
public class WorldParticles extends Module implements WorldRenderContributions.PostEffects, WorldRenderContributions.Contributor {
    private static final float SPRITE_SIZE_MULTIPLIER = 4.0f;
    private static final float SPRITE_ALPHA_MULTIPLIER = 0.40f;
    private static final float DIAGONAL_ALPHA_MULTIPLIER = 0.40f;
    private static final float OUTLINE_ALPHA_MULTIPLIER = 205.0f / 255.0f;
    private static final float QUAD_SWAY_MULTIPLIER = 0.22f;
    private static final float QUAD_BREATHE_MULTIPLIER = 0.10f;
    private static final float QUAD_ROLL_SPEED = 0.32f;
    private static final float BUBBLE_FILL_SIZE_MULTIPLIER = 3.15f;
    private static final float QUAD_CULL_EXTENT_MULTIPLIER = 7.0f;
    private static final float BUBBLE_CULL_EXTENT_MULTIPLIER = BUBBLE_FILL_SIZE_MULTIPLIER * 1.18f;
    private static final int BUBBLE_SPHERE_STACKS = 16;
    private static final int BUBBLE_SPHERE_SLICES = 32;
    private static final int BUBBLE_SPHERE_ROW_SIZE = BUBBLE_SPHERE_SLICES + 1;
    private static final int BUBBLE_SPHERE_SAMPLE_COUNT = (BUBBLE_SPHERE_STACKS + 1) * BUBBLE_SPHERE_ROW_SIZE;
    private static final int BUBBLE_SPHERE_INTERIOR_STACKS = BUBBLE_SPHERE_STACKS - 1;
    private static final int BUBBLE_SPHERE_MESH_VERTEX_COUNT = 2 + BUBBLE_SPHERE_INTERIOR_STACKS * BUBBLE_SPHERE_SLICES;
    private static final int BUBBLE_SPHERE_MESH_INDEX_COUNT = 6 * BUBBLE_SPHERE_SLICES * BUBBLE_SPHERE_INTERIOR_STACKS;
    private static final float[] BUBBLE_SPHERE_X = new float[BUBBLE_SPHERE_SAMPLE_COUNT];
    private static final float[] BUBBLE_SPHERE_Y = new float[BUBBLE_SPHERE_SAMPLE_COUNT];
    private static final float[] BUBBLE_SPHERE_Z = new float[BUBBLE_SPHERE_SAMPLE_COUNT];
    private static final float FUNNEL_EYE_SIZE_MULTIPLIER = 4.35f;
    private static final float FUNNEL_DISTORTION_SIZE_MULTIPLIER = 5.25f;
    private static final float FUNNEL_DISTORTION_OUTER_SIZE_MULTIPLIER = 6.85f;
    private static final float FUNNEL_DISTORTION_INNER_SIZE_MULTIPLIER = 3.95f;
    private static final float FUNNEL_EYE_ALPHA_MULTIPLIER = 0.72f;
    private static final float FUNNEL_DISTORTION_ALPHA_MULTIPLIER = 0.16f;
    private static final float FUNNEL_DISTORTION_OUTER_ALPHA_MULTIPLIER = 0.085f;
    private static final float FUNNEL_DISTORTION_INNER_ALPHA_MULTIPLIER = 0.115f;
    private static final float FUNNEL_RIM_ALPHA_MULTIPLIER = 0.22f;
    private static final float FUNNEL_GHOST_ALPHA_MULTIPLIER = 0.18f;
    private static final float FUNNEL_FLASH_ALPHA_MULTIPLIER = 0.34f;
    private static final float FUNNEL_LEAK_ALPHA_MULTIPLIER = 0.32f;
    private static final float MOTION_SCALE = 0.04f;
    private static final ParticleSimulationProfile PARTICLE_SIMULATION =
            ParticleSimulationProfile.drag(0.98f, 0.98f);
    private static final long ALPHA_ANIM_MS = 1000L;
    private static final int[][] CUBE_EDGES = {
            {0, 1}, {1, 2}, {2, 3}, {3, 0},
            {4, 5}, {5, 6}, {6, 7}, {7, 4},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };
    private static final int[][] BODY_DIAGONALS = {
            {0, 6}, {1, 7}, {2, 4}, {3, 5}
    };

    static {
        int vertex = 0;
        for (int stack = 0; stack <= BUBBLE_SPHERE_STACKS; stack++) {
            float theta = (float) Math.PI * stack / (float) BUBBLE_SPHERE_STACKS;
            float sinTheta = (float) Math.sin(theta);
            float y = (float) Math.cos(theta);
            for (int slice = 0; slice <= BUBBLE_SPHERE_SLICES; slice++) {
                float phi = (float) (Math.PI * 2.0) * slice / (float) BUBBLE_SPHERE_SLICES;
                BUBBLE_SPHERE_X[vertex] = (float) Math.cos(phi) * sinTheta;
                BUBBLE_SPHERE_Y[vertex] = y;
                BUBBLE_SPHERE_Z[vertex] = (float) Math.sin(phi) * sinTheta;
                vertex++;
            }
        }
    }

    private final Minecraft mc = Minecraft.getInstance();
    @SettingId("mode") private final EnumValue<Mode> mode =
            new EnumValue<>("mode", Mode.QUADS, Mode.values());
    @CommonSetting({"render.depth_test", "depth_test"}) @SettingId private final BooleanValue depthTest =
            new BooleanValue("depth_test", true);
    @CommonSetting("render.primary_color") @SettingId private final RGBAColorValue color =
            new RGBAColorValue("color", "#FF8ED4FF");
    @SettingId("color_mode") private final ModeValue colorMode =
            new ModeValue("worldParticlesColorMode", "Theme", "Static", "Rainbow", "LightRainbow", "Sky", "Fade", "DoubleColor", "Analogous", "Theme");
    @SettingId("color_speed") private final NumberValue<Integer> colorSpeed =
            new NumberValue<Integer>("worldParticlesColorSpeed", 18, 2, 54);
    @SettingId("color_phase") private final NumberValue<Integer> colorPhase =
            new NumberValue<Integer>("worldParticlesColorPhase", 0, 0, 360);
    @SettingId("color_spread") private final NumberValue<Integer> colorSpread =
            new NumberValue<Integer>("worldParticlesColorSpread", 90, -720, 720);
    @SettingId("texture_gradient") private final BooleanValue textureGradient =
            new BooleanValue("worldParticlesTextureGradient", false).visibleWhen(() -> !isBubbleMode() && !isDashMode());
    @SettingId("texture_gradient_angle") private final NumberValue<Float> textureGradientAngle =
            new NumberValue<Float>("worldParticlesTextureGradientAngle", 90.0f, -180.0f, 180.0f).visibleWhen(() -> !isBubbleMode() && !isDashMode() && textureGradient.get());
    @SettingId("color2") private final RGBAColorValue color2 =
            new RGBAColorValue("worldParticlesColor2", "#FF55FFFF").visibleWhen(() -> usesSecondaryColor() || (!isDashMode() && textureGradient.get()));
    @SettingId private final NumberValue<Integer> maxParticles =
            new NumberValue<Integer>("max_particles", 100, 1, 400).visibleWhen(this::isLegacyMode);
    @SettingId private final NumberValue<Integer> spawnPerTick =
            new NumberValue<Integer>("spawn_per_tick", 1, 1, 20).visibleWhen(this::isLegacyMode);
    @SettingId private final NumberValue<Double> radius =
            new NumberValue<Double>("radius", 20.0, 1.0, 64.0).visibleWhen(this::isLegacyMode);
    @SettingId private final NumberValue<Double> height =
            new NumberValue<Double>("height", 5.0, 0.5, 16.0).visibleWhen(this::isLegacyMode);
    @SettingId private final NumberValue<Integer> lifeMinMs =
            new NumberValue<Integer>("life_min_ms", 1500, 100, 10000).visibleWhen(this::isLegacyMode);
    @SettingId private final NumberValue<Integer> lifeMaxMs =
            new NumberValue<Integer>("life_max_ms", 4500, 100, 15000).visibleWhen(this::isLegacyMode);
    @SettingId private final NumberValue<Double> sizeMin =
            new NumberValue<Double>("size_min", 0.10, 0.02, 1.0).visibleWhen(this::isLegacyMode);
    @SettingId private final NumberValue<Double> sizeMax =
            new NumberValue<Double>("size_max", 0.30, 0.02, 1.5).visibleWhen(this::isLegacyMode);
    @SettingId private final NumberValue<Double> lineWidth =
            new NumberValue<Double>("line_width", 1.0, 0.5, 4.0).visibleWhen(() -> mode.get() == Mode.QUADS);
    @SettingId("funnel_tint_mode") private final EnumValue<ColorBlendMode> funnelTintMode =
            new EnumValue<>("funnel_tint_mode", ColorBlendMode.ORIGINAL, ColorBlendMode.values()).visibleWhen(this::isFunnelMode);
    @SettingId("funnel_tint_sync_theme") private final BooleanValue funnelTintSyncTheme =
            new BooleanValue("funnel_tint_sync_theme", true).visibleWhen(this::isFunnelTintControlsVisible);
    @SettingId("funnel_tint_color") private final RGBColorValue funnelTintColor =
            new RGBColorValue("funnel_tint_color", "#78D7FF").visibleWhen(this::isManualFunnelTintVisible);
    @SettingId("funnel_tint_strength") private final NumberValue<Float> funnelTintStrength =
            new NumberValue<Float>("funnel_tint_strength", 0.45f, 0.0f, 1.0f).visibleWhen(this::isFunnelTintControlsVisible);
    @SettingId("sprite_shape") private final EnumValue<AmbientParticleField.Shape> spriteShape = new EnumValue<>("sprite_shape", AmbientParticleField.Shape.MIXED, AmbientParticleField.Shape.values()).visibleWhen(this::isSpriteMode);
    @SettingId private final NumberValue<Integer> spriteLimit = new NumberValue<Integer>("sprite_limit", 1500, 1, 1500).visibleWhen(this::isSpriteMode);
    @SettingId private final NumberValue<Integer> spriteCount = new NumberValue<Integer>("sprite_count", 15, 1, 60).visibleWhen(this::isSpriteMode);
    @SettingId private final NumberValue<Float> spriteRadius = new NumberValue<Float>("sprite_radius", 50f, 10f, 50f).visibleWhen(this::isSpriteMode);
    @SettingId private final NumberValue<Float> spriteHeight = new NumberValue<Float>("sprite_height", 30f, 0.55f, 30f).visibleWhen(this::isSpriteMode);
    @SettingId private final NumberValue<Integer> spriteSize = new NumberValue<Integer>("sprite_size", 150, 100, 200).visibleWhen(this::isSpriteMode);
    @SettingId("sprite_scale_alpha") private final BooleanValue spriteScaleAlpha = new BooleanValue("sprite_scale_alpha", true).visibleWhen(this::isSpriteMode);
    @SettingId private final NumberValue<Integer> spriteFade = new NumberValue<Integer>("sprite_fade_ms", 800, 150, 1500).visibleWhen(this::isSpriteMode);
    @SettingId private final NumberValue<Float> spriteMotion = new NumberValue<Float>("sprite_motion", 1f, 0.1f, 2f).visibleWhen(this::isSpriteMode);
    @SettingId private final NumberValue<Float> spriteGravity = new NumberValue<Float>("sprite_gravity", 0f, -10f, 10f).visibleWhen(this::isSpriteMode);
    @SettingId private final NumberValue<Float> spriteLateral = new NumberValue<Float>("sprite_lateral", 0f, -17.5f, 17.5f).visibleWhen(this::isSpriteMode);
    @SettingId private final NumberValue<Float> spriteLongitudinal = new NumberValue<Float>("sprite_longitudinal", 17.5f, -17.5f, 17.5f).visibleWhen(this::isSpriteMode);
    @SettingId("sprite_collision") private final EnumValue<AmbientParticleField.Collision> spriteCollision = new EnumValue<>("sprite_collision", AmbientParticleField.Collision.BOUNCE, AmbientParticleField.Collision.values()).visibleWhen(this::isSpriteMode);
    @SettingId private final NumberValue<Integer> dashCount = new NumberValue<Integer>("dash_count", 70, 10, 220).visibleWhen(this::isDashMode);
    @SettingId private final NumberValue<Integer> dashLength = new NumberValue<Integer>("dash_length", 100, 25, 300).visibleWhen(this::isDashMode);
    @SettingId private final NumberValue<Integer> dashThickness = new NumberValue<Integer>("dash_thickness", 100, 25, 300).visibleWhen(this::isDashMode);
    @SettingId private final NumberValue<Integer> dashSpeed = new NumberValue<Integer>("dash_speed", 100, 30, 250).visibleWhen(this::isDashMode);
    @SettingId private final NumberValue<Float> dashRadius = new NumberValue<Float>("dash_radius", 4f, 1f, 12f).visibleWhen(this::isDashMode);
    @SettingId private final NumberValue<Integer> dashSpread = new NumberValue<Integer>("dash_spread", 20, 0, 60).visibleWhen(this::isDashMode);
    @SettingId private final NumberValue<Integer> dashOpacity = new NumberValue<Integer>("dash_opacity", 85, 5, 100).visibleWhen(this::isDashMode);
    @SettingId private final NumberValue<Integer> dashGlow = new NumberValue<Integer>("dash_glow", 60, 0, 100).visibleWhen(this::isDashMode);
    @SettingId("dash_motion_only") private final BooleanValue dashMotionOnly = new BooleanValue("dash_motion_only", true).visibleWhen(this::isDashMode);
    private final AmbientParticleField ambient = new AmbientParticleField();
    private final IntUnaryOperator ambientColorOp = this::ambientColor;
    private final IntUnaryOperator ambientSecondaryColorOp = this::ambientSecondaryColor;
    private Mode activeMode;
    private final List<Particle> particles = new ArrayList<>();

    private static double randomDoubleClosed(ThreadLocalRandom random, double min, double max) {
        if (!Double.isFinite(min) || !Double.isFinite(max)) {
            return 0.02;
        }
        double low = Math.min(min, max);
        double high = Math.max(min, max);
        if (high <= low) {
            return low;
        }
        return random.nextDouble(low, high);
    }

    private static long randomLongClosed(ThreadLocalRandom random, long min, long max) {
        long low = Math.min(min, max);
        long high = Math.max(min, max);
        if (high <= low) {
            return low;
        }
        if (high == Long.MAX_VALUE) {
            return random.nextLong(low, Long.MAX_VALUE) + 1L;
        }
        return random.nextLong(low, high + 1L);
    }

    // Mutable scratch storage used only during render-thread particle submission.
    private static final Vector3f SCRATCH_RIGHT = new Vector3f();
    private static final Vector3f SCRATCH_UP = new Vector3f();
    private static final Vector3f[] CUBE_CORNERS = {
            new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f(),
            new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()
    };
    private static final Quaternionf SCRATCH_QUATERNION = new Quaternionf();

    private static void addBillboardQuad(MeshBuilder mesh, double cx, double cy, double cz,
                                         float size, Quaternionf camRot, int argb) {
        addBillboardQuad(mesh, cx, cy, cz, size, camRot, 0.0f, argb);
    }

    private static void addBillboardQuad(MeshBuilder mesh, double cx, double cy, double cz,
                                         float size, Quaternionf camRot, float rollRadians, int argb) {
        addBillboardQuadGradient(mesh, cx, cy, cz, size, camRot, rollRadians, argb, argb, argb, argb);
    }

    private static void addBillboardQuadGradient(MeshBuilder mesh, double cx, double cy, double cz,
                                                 float size, Quaternionf camRot, float rollRadians,
                                                 int bottomLeftArgb,
                                                 int bottomRightArgb,
                                                 int topRightArgb,
                                                 int topLeftArgb) {
        addBillboardQuadGradient(mesh, cx, cy, cz, size,
                SCRATCH_RIGHT.set(1.0f, 0.0f, 0.0f).rotate(camRot),
                SCRATCH_UP.set(0.0f, 1.0f, 0.0f).rotate(camRot),
                rollRadians, bottomLeftArgb, bottomRightArgb, topRightArgb, topLeftArgb);
    }

    private static void addBillboardQuadGradient(MeshBuilder mesh, double cx, double cy, double cz,
                                                 float size, Vector3f baseRight, Vector3f baseUp,
                                                 float rollRadians,
                                                 int bottomLeftArgb,
                                                 int bottomRightArgb,
                                                 int topRightArgb,
                                                 int topLeftArgb) {
        float cos = (float) Math.cos(rollRadians);
        float sin = (float) Math.sin(rollRadians);

        float rightX = (baseRight.x() * cos + baseUp.x() * sin) * size;
        float rightY = (baseRight.y() * cos + baseUp.y() * sin) * size;
        float rightZ = (baseRight.z() * cos + baseUp.z() * sin) * size;
        float upX = (baseUp.x() * cos - baseRight.x() * sin) * size;
        float upY = (baseUp.y() * cos - baseRight.y() * sin) * size;
        float upZ = (baseUp.z() * cos - baseRight.z() * sin) * size;

        double p1x = cx - rightX - upX;
        double p1y = cy - rightY - upY;
        double p1z = cz - rightZ - upZ;
        double p2x = cx + rightX - upX;
        double p2y = cy + rightY - upY;
        double p2z = cz + rightZ - upZ;
        double p3x = cx + rightX + upX;
        double p3y = cy + rightY + upY;
        double p3z = cz + rightZ + upZ;
        double p4x = cx - rightX + upX;
        double p4y = cy - rightY + upY;
        double p4z = cz - rightZ + upZ;

        mesh.ensureQuadCapacity();
        int i1 = mesh.vec3(p1x, p1y, p1z).vec2(0.0, 1.0).colorArgb(bottomLeftArgb).next();
        int i2 = mesh.vec3(p2x, p2y, p2z).vec2(1.0, 1.0).colorArgb(bottomRightArgb).next();
        int i3 = mesh.vec3(p3x, p3y, p3z).vec2(1.0, 0.0).colorArgb(topRightArgb).next();
        int i4 = mesh.vec3(p4x, p4y, p4z).vec2(0.0, 0.0).colorArgb(topLeftArgb).next();
        mesh.quad(i1, i2, i3, i4);
    }

    private static void addBillboardRect(MeshBuilder mesh, double cx, double cy, double cz,
                                         float halfWidth, float halfHeight, Quaternionf camRot,
                                         float rollRadians, int argb) {
        addBillboardRectGradient(mesh, cx, cy, cz, halfWidth, halfHeight, camRot, rollRadians,
                argb, argb, argb, argb);
    }

    private static void addBillboardRectGradient(MeshBuilder mesh, double cx, double cy, double cz,
                                                 float halfWidth, float halfHeight, Quaternionf camRot,
                                                 float rollRadians,
                                                 int bottomLeftArgb, int bottomRightArgb,
                                                 int topRightArgb, int topLeftArgb) {
        Vector3f baseRight = SCRATCH_RIGHT.set(1.0f, 0.0f, 0.0f).rotate(camRot);
        Vector3f baseUp = SCRATCH_UP.set(0.0f, 1.0f, 0.0f).rotate(camRot);
        float cos = (float) Math.cos(rollRadians);
        float sin = (float) Math.sin(rollRadians);

        float rightX = (baseRight.x() * cos + baseUp.x() * sin) * halfWidth;
        float rightY = (baseRight.y() * cos + baseUp.y() * sin) * halfWidth;
        float rightZ = (baseRight.z() * cos + baseUp.z() * sin) * halfWidth;
        float upX = (baseUp.x() * cos - baseRight.x() * sin) * halfHeight;
        float upY = (baseUp.y() * cos - baseRight.y() * sin) * halfHeight;
        float upZ = (baseUp.z() * cos - baseRight.z() * sin) * halfHeight;

        double p1x = cx - rightX - upX;
        double p1y = cy - rightY - upY;
        double p1z = cz - rightZ - upZ;
        double p2x = cx + rightX - upX;
        double p2y = cy + rightY - upY;
        double p2z = cz + rightZ - upZ;
        double p3x = cx + rightX + upX;
        double p3y = cy + rightY + upY;
        double p3z = cz + rightZ + upZ;
        double p4x = cx - rightX + upX;
        double p4y = cy - rightY + upY;
        double p4z = cz - rightZ + upZ;

        mesh.ensureQuadCapacity();
        int i1 = mesh.vec3(p1x, p1y, p1z).vec2(0.0, 1.0).colorArgb(bottomLeftArgb).next();
        int i2 = mesh.vec3(p2x, p2y, p2z).vec2(1.0, 1.0).colorArgb(bottomRightArgb).next();
        int i3 = mesh.vec3(p3x, p3y, p3z).vec2(1.0, 0.0).colorArgb(topRightArgb).next();
        int i4 = mesh.vec3(p4x, p4y, p4z).vec2(0.0, 0.0).colorArgb(topLeftArgb).next();
        mesh.quad(i1, i2, i3, i4);
    }

    private static void addCube(MeshBuilder mesh, double px, double py, double pz,
                                double rotX, double rotY, double rotZ, float size, int diagonalArgb, int outlineArgb) {
        Quaternionf quaternion = SCRATCH_QUATERNION.rotationXYZ((float) rotX, (float) rotY, (float) rotZ);
        Vector3f[] corners = CUBE_CORNERS;
        rotatedCorner(corners[0], -0.5f, -0.5f, -0.5f, quaternion, size, px, py, pz);
        rotatedCorner(corners[1], 0.5f, -0.5f, -0.5f, quaternion, size, px, py, pz);
        rotatedCorner(corners[2], 0.5f, 0.5f, -0.5f, quaternion, size, px, py, pz);
        rotatedCorner(corners[3], -0.5f, 0.5f, -0.5f, quaternion, size, px, py, pz);
        rotatedCorner(corners[4], -0.5f, -0.5f, 0.5f, quaternion, size, px, py, pz);
        rotatedCorner(corners[5], 0.5f, -0.5f, 0.5f, quaternion, size, px, py, pz);
        rotatedCorner(corners[6], 0.5f, 0.5f, 0.5f, quaternion, size, px, py, pz);
        rotatedCorner(corners[7], -0.5f, 0.5f, 0.5f, quaternion, size, px, py, pz);

        for (int[] edge : CUBE_EDGES) {
            addLine(mesh, corners[edge[0]], corners[edge[1]], outlineArgb);
        }
        for (int[] diagonal : BODY_DIAGONALS) {
            addLine(mesh, corners[diagonal[0]], corners[diagonal[1]], diagonalArgb);
        }
    }

    private static void rotatedCorner(Vector3f out, float x, float y, float z, Quaternionf quaternion, float size, double px, double py, double pz) {
        out.set(x, y, z)
                .rotate(quaternion)
                .mul(size)
                .add((float) px, (float) py, (float) pz);
    }

    private static void addLine(MeshBuilder mesh, Vector3f from, Vector3f to, int argb) {
        addLineGradient(mesh, from, to, argb, argb);
    }

    private static void addLineGradient(MeshBuilder mesh, Vector3f from, Vector3f to, int fromArgb, int toArgb) {
        mesh.ensureLineCapacity();
        int i1 = mesh.vec3(from.x(), from.y(), from.z()).colorArgb(fromArgb).next();
        int i2 = mesh.vec3(to.x(), to.y(), to.z()).colorArgb(toArgb).next();
        mesh.line(i1, i2);
    }

    private static void addSphereShell(MeshBuilder mesh,
                                       double cx, double cy, double cz,
                                       float radius,
                                       int baseColor,
                                       float alpha,
                                       float ageSeconds,
                                       float visualPhase) {
        int baseVertex = mesh.getVertexCount();
        mesh.ensureCapacity(BUBBLE_SPHERE_MESH_VERTEX_COUNT, BUBBLE_SPHERE_MESH_INDEX_COUNT);

        addSphereVertex(mesh, cx, cy, cz, radius, baseColor, alpha, ageSeconds, visualPhase, 0);
        for (int stack = 1; stack < BUBBLE_SPHERE_STACKS; stack++) {
            int sampleRow = stack * BUBBLE_SPHERE_ROW_SIZE;
            for (int slice = 0; slice < BUBBLE_SPHERE_SLICES; slice++) {
                addSphereVertex(mesh, cx, cy, cz, radius, baseColor, alpha, ageSeconds, visualPhase,
                        sampleRow + slice);
            }
        }
        addSphereVertex(mesh, cx, cy, cz, radius, baseColor, alpha, ageSeconds, visualPhase,
                BUBBLE_SPHERE_STACKS * BUBBLE_SPHERE_ROW_SIZE);

        int firstRing = baseVertex + 1;
        int bottom = firstRing + BUBBLE_SPHERE_INTERIOR_STACKS * BUBBLE_SPHERE_SLICES;
        for (int slice = 0; slice < BUBBLE_SPHERE_SLICES; slice++) {
            int next = (slice + 1) % BUBBLE_SPHERE_SLICES;
            mesh.triangle(baseVertex, firstRing + next, firstRing + slice);
        }
        for (int stack = 0; stack < BUBBLE_SPHERE_INTERIOR_STACKS - 1; stack++) {
            int row = firstRing + stack * BUBBLE_SPHERE_SLICES;
            int nextRow = row + BUBBLE_SPHERE_SLICES;
            for (int slice = 0; slice < BUBBLE_SPHERE_SLICES; slice++) {
                int next = (slice + 1) % BUBBLE_SPHERE_SLICES;
                int a = row + slice;
                int b = nextRow + slice;
                int c = nextRow + next;
                int d = row + next;
                mesh.triangle(a, c, b);
                mesh.triangle(c, a, d);
            }
        }
        int lastRing = bottom - BUBBLE_SPHERE_SLICES;
        for (int slice = 0; slice < BUBBLE_SPHERE_SLICES; slice++) {
            int next = (slice + 1) % BUBBLE_SPHERE_SLICES;
            mesh.triangle(bottom, lastRing + slice, lastRing + next);
        }
    }

    private static void addSphereVertex(MeshBuilder mesh,
                                        double cx, double cy, double cz,
                                        float radius,
                                        int baseColor,
                                        float alpha,
                                        float ageSeconds,
                                        float visualPhase,
                                        int sample) {
        float nx = BUBBLE_SPHERE_X[sample];
        float ny = BUBBLE_SPHERE_Y[sample];
        float nz = BUBBLE_SPHERE_Z[sample];
        float px = (float) cx + nx * radius;
        float py = (float) cy + ny * radius;
        float pz = (float) cz + nz * radius;

        // Params.xyz = unit normal, Params.w = radius; Params2.xy = age in seconds and phase.
        mesh.vec3(px, py, pz)
                .vec2(0.0, 0.0)
                .colorArgb(multiplyAlpha(baseColor, alpha))
                .vec4(nx, ny, nz, radius)
                .vec4(ageSeconds, visualPhase, 0.0f, 0.0f)
                .next();
    }

    private static int multiplyAlpha(int argb, float alphaMultiplier) {
        int alpha = (argb >>> 24) & 0xFF;
        int outAlpha = Math.clamp(Math.round(alpha * alphaMultiplier), 0, 255);
        return (outAlpha << 24) | (argb & 0x00FFFFFF);
    }

    @Override
    public void onDisable() {
        clearParticles();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        clearParticles();
    }

    private void clearParticles() {
        particles.clear();
        ambient.clear();
        activeMode = null;
    }

    private void updateMode() {
        Mode selected = mode.get();
        if (activeMode == selected) return;
        clearParticles();
        activeMode = selected;
    }

    private int ambientColor(int phase) {
        return particleColorAtPhase(colorPhase.get() + Math.round(phase * colorSpread.get() / 360f));
    }

    private int ambientSecondaryColor(int phase) {
        if (animatedColorMode() == AnimatedRenderColors.Mode.STATIC) return color2.getArgb();
        return particleColorAtPhase(colorPhase.get() + Math.round(phase * colorSpread.get() / 360f)
                + (colorSpread.get() == 0 ? 180 : colorSpread.get()));
    }

    @Override
    public void onTick() {
        if (!isEnabled() || mc.player == null || mc.level == null) {
            clearParticles();
            return;
        }
        updateMode();
        if (isSpriteMode() || isDashMode()) {
            double yaw = Math.toRadians(mc.player.getYRot()
                    + (mc.options.getCameraType().isMirrored() ? 180 : 0));
            double pitch = Math.toRadians(mc.player.getXRot());
            double cosPitch = Math.cos(pitch);
            double lookX = -Math.sin(yaw) * cosPitch;
            double lookY = -Math.sin(pitch);
            double lookZ = Math.cos(yaw) * cosPitch;
            double centerX = mc.player.getX();
            double centerY = mc.player.getY();
            double centerZ = mc.player.getZ();
            if (isSpriteMode()) {
                ambient.tickSprites(mc.level, centerX, centerY, centerZ, lookX, lookY, lookZ,
                        new AmbientParticleField.SpriteSettings(spriteShape.get(), spriteLimit.get(), spriteCount.get(),
                                spriteRadius.get(), spriteHeight.get(), spriteFade.get(), spriteMotion.get(), spriteGravity.get(),
                                spriteLateral.get(), spriteLongitudinal.get(), spriteCollision.get()));
                return;
            }
            ambient.tickDashes(mc.level, centerX, centerY, centerZ,
                    centerX, mc.player.getEyeY(), centerZ, lookX, lookY, lookZ,
                    new AmbientParticleField.DashSettings(dashCount.get(), dashRadius.get(), dashLength.get() / 100.0,
                            dashThickness.get() / 100.0, dashSpeed.get() / 100.0, dashSpread.get(), dashMotionOnly.get()));
            return;
        }

        long nowMs = System.currentTimeMillis();
        for (int i = particles.size() - 1; i >= 0; i--) {
            if (particles.get(i).isExpired(nowMs)) particles.remove(i);
        }
        for (Particle particle : particles) {
            particle.tick();
        }

        int targetCount = Math.max(1, maxParticles.get());
        int available = targetCount - particles.size();
        if (available <= 0) {
            return;
        }

        int spawnCount = Math.clamp(spawnPerTick.get(), 0, available);
        for (int i = 0; i < spawnCount; i++) {
            Particle particle = createParticle();
            if (particle != null) {
                particles.add(particle);
            }
        }
    }

    @Override
    public void prepareWorldEffects(float tickDelta) {
        if (!isEnabled() || activeMode != mode.get() || !isFunnelMode() || particles.isEmpty() || mc.player == null || mc.level == null) {
            return;
        }
        submitFunnelPostMasks(tickDelta);
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || mc.player == null || mc.level == null || activeMode != mode.get()) {
            return;
        }

        {
            if (isSpriteMode()) {
                ambient.renderSprites(renderer, depthTest.get(), Math.clamp(tickDelta, 0f, 1f), spriteSize.get(),
                        spriteScaleAlpha.get(), textureGradient.get(), textureGradientAngle.get(),
                        ambientColorOp, ambientSecondaryColorOp);
                return;
            }
            if (isDashMode()) {
                ambient.renderDashes(renderer, depthTest.get(), Math.clamp(tickDelta, 0f, 1f),
                        dashOpacity.get() / 100f, dashGlow.get() / 100f,
                        ambientColorOp, colorSpread.get() == 0 ? 0 : 360);
                return;
            }
            if (particles.isEmpty()) return;
            if (isFunnelMode()) {
                renderFunnel(renderer, true, Renderer3D.DepthMode.PRE_DEPTH, tickDelta);
                return;
            }

            boolean useDepth = depthTest.get();
            Renderer3D.DepthMode depthMode = useDepth ? Renderer3D.DepthMode.PRE_DEPTH : Renderer3D.DepthMode.NONE;

            boolean bubbleMode = isBubbleMode();
            MeshBuilder spriteMesh = bubbleMode ? null : renderer.batchTextured(
                    useDepth ? WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE_LIQUID_IGNORE
                            : WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE,
                    TextureStorage.BLOOM,
                    depthMode
            );

            MeshBuilder lineMesh = null;
            if (!bubbleMode) {
                float prevLineWidth = RenderState.lineWidth;
                try {
                    RenderState.lineWidth = Math.max(0.5f, lineWidth.get().floatValue());
                    lineMesh = renderer.batch(
                            useDepth ? WorldRenderPipelines.WORLD_COLORED_LINES_LIQUID_IGNORE
                                    : WorldRenderPipelines.WORLD_COLORED_LINES,
                            depthMode
                    );
                } finally {
                    RenderState.lineWidth = prevLineWidth;
                }
            }

            Quaternionf camRot = RenderState.cameraRotation;
            MeshBuilder bubbleShellMesh = bubbleMode
                    ? renderer.batch(
                            useDepth ? WorldRenderPipelines.WORLD_BUBBLE_SURFACE_DEPTH
                                    : WorldRenderPipelines.WORLD_BUBBLE_SURFACE,
                            depthMode
                    )
                    : null;

            int particleCount = particles.size();
            if (bubbleShellMesh != null) {
                bubbleShellMesh.ensureCapacity(
                        particleCount * BUBBLE_SPHERE_MESH_VERTEX_COUNT,
                        particleCount * BUBBLE_SPHERE_MESH_INDEX_COUNT
                );
            }
            if (spriteMesh != null) {
                spriteMesh.ensureCapacity(particleCount * 4, particleCount * 6);
            }
            if (lineMesh != null) {
                lineMesh.ensureCapacity(
                        particleCount * 32,
                        particleCount * 32
                );
            }

            long nowMs = System.currentTimeMillis();
            {
                for (int i = 0; i < particles.size(); i++) {
                    Particle particle = particles.get(i);
                    float alpha = particle.alpha(nowMs);
                    if (alpha <= 0.003f) {
                        continue;
                    }

                    if (bubbleMode) {
                        double px = particle.interpolatedX(tickDelta);
                        double py = particle.interpolatedY(tickDelta);
                        double pz = particle.interpolatedZ(tickDelta);
                        if (!bubbleInFrustum(particle, px, py, pz)) {
                            continue;
                        }
                        renderAirBubble(bubbleShellMesh, particle, px, py, pz,
                                alpha, colorForParticle(particle, i), nowMs);
                        continue;
                    }

                    double px = particle.interpolatedX(tickDelta);
                    double py = particle.interpolatedY(tickDelta);
                    double pz = particle.interpolatedZ(tickDelta);
                    if (!quadInFrustum(particle, px, py, pz)) {
                        continue;
                    }
                    int baseColor = colorForParticle(particle, i);

                    long ageMs = particle.ageMs(nowMs);
                    float ageSeconds = ageMs * 0.001f;
                    float pulse = Easing.SMOOTHSTEP.applyClampedIeee(
                            0.5f + 0.5f * (float) Math.sin(ageSeconds * 1.65f + particle.visualPhase));
                    float appear = Easing.OUT_CUBIC.applyClampedIeee(ageMs / 420.0f);
                    float visualScale = (0.72f + 0.28f * appear)
                            * (1.0f - QUAD_BREATHE_MULTIPLIER * 0.5f + QUAD_BREATHE_MULTIPLIER * pulse);
                    float sway = particle.size * QUAD_SWAY_MULTIPLIER;
                    float orbit = ageSeconds * 0.54f + particle.visualPhase;
                    px += Math.cos(orbit) * sway;
                    py += Math.sin(ageSeconds * 0.78f + particle.visualPhase) * sway * 0.32f;
                    pz += Math.sin(orbit) * sway;

                    if (spriteMesh != null) {
                        int spriteArgb = multiplyAlpha(baseColor, alpha * SPRITE_ALPHA_MULTIPLIER);
                        int spriteArgb2 = multiplyAlpha(gradientColorForParticle(particle, i), alpha * SPRITE_ALPHA_MULTIPLIER);
                        float roll = particle.visualPhase + ageSeconds * QUAD_ROLL_SPEED;
                        addTexturedBillboardGradient(spriteMesh, px, py, pz,
                                particle.size * SPRITE_SIZE_MULTIPLIER * visualScale, camRot, roll, spriteArgb, spriteArgb2);
                    }

                    if (lineMesh != null) {
                        int diagonalArgb = multiplyAlpha(baseColor, alpha * DIAGONAL_ALPHA_MULTIPLIER);
                        int outlineArgb = multiplyAlpha(baseColor, alpha * OUTLINE_ALPHA_MULTIPLIER);
                        addCube(lineMesh, px, py, pz,
                                particle.interpolatedRotationX(tickDelta),
                                particle.interpolatedRotationY(tickDelta),
                                particle.interpolatedRotationZ(tickDelta),
                                particle.size * visualScale, diagonalArgb, outlineArgb);
                    }
                }
            }
        }
    }

    private void renderFunnel(Renderer3D renderer, boolean useDepth, Renderer3D.DepthMode depthMode, float tickDelta) {
        ColorBlendMode tintMode = funnelTintMode.get();
        TextureTintUniforms.update(
                funnelTintRgb(),
                tintMode == ColorBlendMode.ORIGINAL ? 0.0f : Math.clamp(funnelTintStrength.get(), 0.0f, 1.0f),
                tintMode.ordinal()
        );

        MeshBuilder eyeMesh = tintedTexturedBatch(renderer, useDepth, depthMode, TextureStorage.FUNNEL_EYE);
        MeshBuilder bloomMesh = tintedTexturedBatch(renderer, useDepth, depthMode, TextureStorage.BLOOM);
        if (eyeMesh == null && bloomMesh == null) {
            return;
        }

        int particleCount = particles.size();
        if (eyeMesh != null) {
            eyeMesh.ensureCapacity(particleCount * 16, particleCount * 24);
        }
        if (bloomMesh != null) {
            bloomMesh.ensureCapacity(particleCount * 20, particleCount * 30);
        }

        Quaternionf camRot = RenderState.cameraRotation;
        for (int i = 0; i < particles.size(); i++) {
            Particle particle = particles.get(i);
            float alpha = particle.funnelAlpha();
            if (alpha <= 0.003f) {
                continue;
            }

            double px = particle.interpolatedX(tickDelta);
            double py = particle.interpolatedY(tickDelta);
            double pz = particle.interpolatedZ(tickDelta);
            int baseColor = colorForParticle(particle, i);
            int gradientColor = gradientColorForParticle(particle, i);
            float ageSeconds = particle.ageMs() / 1000.0f;
            float scale = particle.funnelScale();
            float pulse = 0.5f + 0.5f * (float) Math.sin(particle.ageMs() * 0.0048f + particle.visualPhase);
            float rimPulse = Easing.SMOOTHSTEP.applyClampedIeee(pulse);
            if (!funnelVisible(particle, px, py, pz, scale)) {
                continue;
            }

            if (eyeMesh != null) {
                float eyeRoll = -particle.visualPhase * 0.42f + ageSeconds * particle.eyeSpin;
                int rimArgb = funnelColor(baseColor, 0xFFC76A, alpha * FUNNEL_RIM_ALPHA_MULTIPLIER * (0.62f + rimPulse * 0.38f));
                int rimArgb2 = funnelColor(gradientColor, 0xFFC76A, alpha * FUNNEL_RIM_ALPHA_MULTIPLIER * (0.62f + rimPulse * 0.38f));
                addTexturedBillboardGradient(
                        eyeMesh,
                        px, py, pz,
                        particle.size * (FUNNEL_EYE_SIZE_MULTIPLIER + 0.48f) * scale * (1.0f + rimPulse * 0.045f),
                        camRot,
                        eyeRoll - 0.18f,
                        rimArgb, rimArgb2
                );

                int ghostA = funnelColor(baseColor, 0x92E8FF, alpha * FUNNEL_GHOST_ALPHA_MULTIPLIER * (0.70f + rimPulse * 0.16f));
                int ghostA2 = funnelColor(gradientColor, 0x92E8FF, alpha * FUNNEL_GHOST_ALPHA_MULTIPLIER * (0.70f + rimPulse * 0.16f));
                addTexturedBillboardGradient(
                        eyeMesh,
                        px, py, pz,
                        particle.size * 3.74f * scale,
                        camRot,
                        eyeRoll + 0.74f,
                        ghostA, ghostA2
                );

                int ghostB = funnelColor(baseColor, 0xFF9D47, alpha * FUNNEL_GHOST_ALPHA_MULTIPLIER * 0.68f * (1.0f - rimPulse * 0.18f));
                int ghostB2 = funnelColor(gradientColor, 0xFF9D47, alpha * FUNNEL_GHOST_ALPHA_MULTIPLIER * 0.68f * (1.0f - rimPulse * 0.18f));
                addTexturedBillboardGradient(
                        eyeMesh,
                        px, py, pz,
                        particle.size * 4.88f * scale,
                        camRot,
                        eyeRoll - 1.06f,
                        ghostB, ghostB2
                );

                int eyeArgb = funnelColor(baseColor, 0xFFFFFF, alpha * FUNNEL_EYE_ALPHA_MULTIPLIER);
                int eyeArgb2 = funnelColor(gradientColor, 0xFFFFFF, alpha * FUNNEL_EYE_ALPHA_MULTIPLIER);
                addTexturedBillboardGradient(
                        eyeMesh,
                        px, py, pz,
                        particle.size * FUNNEL_EYE_SIZE_MULTIPLIER * scale,
                        camRot,
                        eyeRoll,
                        eyeArgb, eyeArgb2
                );
            }

            if (bloomMesh != null) {
                renderFunnelLeaks(bloomMesh, particle, px, py, pz, camRot, alpha, scale, baseColor, gradientColor, ageSeconds);

                float lifeT = particle.lifeProgress();
                float flashCenter = 0.34f + ColorEffects.hash01(particle.visualPhase + 5.73f) * 0.38f;
                float flash = 1.0f - Easing.SMOOTHSTEP.applyClampedIeee(Math.clamp(Math.abs(lifeT - flashCenter) / 0.13f, 0.0f, 1.0f));
                if (flash > 0.002f) {
                    int flashArgb = funnelColor(baseColor, 0x7FE8FF, alpha * FUNNEL_FLASH_ALPHA_MULTIPLIER * flash);
                    int flashArgb2 = funnelColor(gradientColor, 0x7FE8FF, alpha * FUNNEL_FLASH_ALPHA_MULTIPLIER * flash);
                    addTexturedBillboardGradient(
                            bloomMesh,
                            px, py, pz,
                            particle.size * (1.45f + flash * 0.82f) * scale,
                            camRot,
                            particle.visualPhase * 0.21f,
                            flashArgb, flashArgb2
                    );
                }
            }
        }
    }

    private void submitFunnelPostMasks(float tickDelta) {
        for (Particle particle : particles) {
            float alpha = particle.funnelAlpha();
            if (alpha <= 0.003f) continue;

            double px = particle.interpolatedX(tickDelta);
            double py = particle.interpolatedY(tickDelta);
            double pz = particle.interpolatedZ(tickDelta);
            float ageSeconds = particle.ageMs() / 1000.0f;
            float scale = particle.funnelScale();
            if (!funnelVisible(particle, px, py, pz, scale)) continue;
            float pulse = 0.5f + 0.5f * (float) Math.sin(particle.ageMs() * 0.0048f + particle.visualPhase);
            float rimPulse = Easing.SMOOTHSTEP.applyClampedIeee(pulse);
            float outerRoll = particle.visualPhase * 0.63f - ageSeconds * particle.distortionSpin * 0.54f;
            float distortionRoll = particle.visualPhase + ageSeconds * particle.distortionSpin;
            WorldPostProcessMasks.distortionBillboard(
                    TextureStorage.FUNNEL_DISTORTION,
                    px, py, pz,
                    particle.size * FUNNEL_DISTORTION_OUTER_SIZE_MULTIPLIER * scale * (1.0f + rimPulse * 0.055f),
                    outerRoll,
                    0.34f + rimPulse * 0.10f,
                    -0.55f,
                    alpha * 0.72f
            );
            WorldPostProcessMasks.distortionBillboard(
                    TextureStorage.FUNNEL_DISTORTION,
                    px, py, pz,
                    particle.size * FUNNEL_DISTORTION_SIZE_MULTIPLIER * scale,
                    distortionRoll,
                    0.62f,
                    0.72f,
                    alpha * 0.92f
            );
        }
    }

    private static boolean funnelVisible(Particle particle, double px, double py, double pz, float scale) {
        double extent = particle.size * FUNNEL_DISTORTION_OUTER_SIZE_MULTIPLIER * Math.max(0.1f, scale) * 1.52;
        double minX = px - extent;
        double minY = py - extent;
        double minZ = pz - extent;
        double maxX = px + extent;
        double maxY = py + extent;
        double maxZ = pz + extent;
        return Renderer3D.Culling.isInFrustum(minX, minY, minZ, maxX, maxY, maxZ)
                && Renderer3D.Culling.isSectionVisible(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private void renderAirBubble(MeshBuilder shellMesh,
                                 Particle particle,
                                 double px, double py, double pz,
                                 float alpha,
                                 int baseColor,
                                 long nowMs) {
        if (shellMesh == null) return;

        long ageMs = particle.ageMs(nowMs);
        float ageSeconds = ageMs / 1000.0f;
        float pulse = 0.5f + 0.5f * (float) Math.sin(ageSeconds * 3.1f + particle.visualPhase);
        float pop = 1.0f + Easing.SMOOTHSTEP.applyClampedIeee(pulse) * 0.065f;
        float sphereRadius = particle.size * BUBBLE_FILL_SIZE_MULTIPLIER * pop;

        addSphereShell(shellMesh, px, py, pz, sphereRadius, baseColor, alpha, ageSeconds, particle.visualPhase);
    }

    private static boolean quadInFrustum(Particle particle, double x, double y, double z) {
        // Sprite half-diagonal at peak breathe scale plus orbit sway, with margin.
        double extent = particle.size * QUAD_CULL_EXTENT_MULTIPLIER;
        return Renderer3D.Culling.isInFrustum(x - extent, y - extent, z - extent,
                x + extent, y + extent, z + extent);
    }

    private static boolean bubbleInFrustum(Particle particle, double px, double py, double pz) {
        // The culling bound must include the maximum animated shell extent.
        double extent = particle.size * BUBBLE_CULL_EXTENT_MULTIPLIER;
        return Renderer3D.Culling.isInFrustum(
                px - extent, py - extent, pz - extent,
                px + extent, py + extent, pz + extent);
    }

    private MeshBuilder tintedTexturedBatch(Renderer3D renderer,
                                            boolean useDepth,
                                            Renderer3D.DepthMode depthMode,
                                            Identifier texture) {
        return renderer.batch(
                useDepth
                        ? WorldRenderPipelines.WORLD_TEXTURED_TINT_ADDITIVE_LIQUID_IGNORE
                        : WorldRenderPipelines.WORLD_TEXTURED_TINT_ADDITIVE,
                depthMode,
                Renderer3D.BatchBindings.none()
                        .withSampler("u_Texture", texture)
                        .withUniform("TextureTint", TextureTintUniforms.get())
        );
    }

    private Particle createParticle() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double range = Math.max(0.1, radius.get());
        double heightRange = Math.max(0.1, height.get());
        double px = mc.player.getX() + random.nextDouble(-range, range);
        double py = mc.player.getY() + random.nextDouble(0.0, heightRange);
        double pz = mc.player.getZ() + random.nextDouble(-range, range);

        boolean bubbleMode = isBubbleMode();
        double motionX, motionY, motionZ;
        if (bubbleMode) {
            motionX = random.nextDouble(-0.42, 0.42) * MOTION_SCALE;
            motionY = random.nextDouble(1.10, 2.55) * MOTION_SCALE;
            motionZ = random.nextDouble(-0.42, 0.42) * MOTION_SCALE;
        } else {
            motionX = random.nextDouble(-1.0, 1.0) * MOTION_SCALE;
            motionY = random.nextDouble(0.0, 2.0) * MOTION_SCALE;
            motionZ = random.nextDouble(-1.0, 1.0) * MOTION_SCALE;
        }
        double rotationX = random.nextDouble(-1.0, 1.0) * MOTION_SCALE;
        double rotationY = random.nextDouble(-1.0, 1.0) * MOTION_SCALE;
        double rotationZ = random.nextDouble(-1.0, 1.0) * MOTION_SCALE;

        int minLife = Math.max(1, Math.min(lifeMinMs.get(), lifeMaxMs.get()));
        int maxLife = Math.max(minLife, Math.max(lifeMinMs.get(), lifeMaxMs.get()));
        long life = randomLongClosed(random, minLife, maxLife);

        double minSize = Math.max(0.02, Math.min(sizeMin.get(), sizeMax.get()));
        double maxSize = Math.max(minSize, Math.max(sizeMin.get(), sizeMax.get()));
        float size = (float) randomDoubleClosed(random, minSize, maxSize);

        float visualPhase = (float) random.nextDouble(0.0, Math.PI * 2.0);
        float eyeSpin = (float) random.nextDouble(0.38, 0.72);
        float distortionSpin = (float) random.nextDouble(-0.28, -0.12);

        return new Particle(px, py, pz,
                motionX, motionY, motionZ,
                rotationX, rotationY, rotationZ,
                life, size, visualPhase, eyeSpin, distortionSpin);
    }

    private void renderFunnelLeaks(MeshBuilder mesh,
                                   Particle particle,
                                   double px, double py, double pz,
                                   Quaternionf camRot,
                                   float alpha,
                                   float scale,
                                   int baseColor,
                                   int gradientColor,
                                   float ageSeconds) {
        for (int i = 0; i < 4; i++) {
            float seed = ColorEffects.hash01(particle.visualPhase + i * 13.17f);
            float angle = particle.visualPhase + i * 1.5708f + ageSeconds * (0.28f + seed * 0.16f);
            float distance = particle.size * scale * (1.45f + seed * 1.10f);
            SCRATCH_RIGHT.set(1.0f, 0.0f, 0.0f).rotate(camRot).mul((float) Math.cos(angle) * distance);
            SCRATCH_UP.set(0.0f, 1.0f, 0.0f).rotate(camRot).mul((float) Math.sin(angle) * distance);
            double leakX = px + (SCRATCH_RIGHT.x() + SCRATCH_UP.x());
            double leakY = py + (SCRATCH_RIGHT.y() + SCRATCH_UP.y());
            double leakZ = pz + (SCRATCH_RIGHT.z() + SCRATCH_UP.z());

            float wave = 0.5f + 0.5f * (float) Math.sin(ageSeconds * (2.0f + seed * 0.9f) + particle.visualPhase + i);
            float leakAlpha = alpha * FUNNEL_LEAK_ALPHA_MULTIPLIER * (0.45f + Easing.SMOOTHSTEP.applyClampedIeee(wave) * 0.55f);
            int leakRgb = switch (i & 3) {
                case 0 -> 0xFF3A24;
                case 1 -> 0xA7FF2E;
                case 2 -> 0xFFD84E;
                default -> 0x55F7FF;
            };

            addTexturedBillboardRectGradient(
                    mesh,
                    leakX, leakY, leakZ,
                    particle.size * scale * (0.055f + seed * 0.035f),
                    particle.size * scale * (0.42f + seed * 0.34f),
                    camRot,
                    angle - 1.5708f,
                    funnelColor(baseColor, leakRgb, leakAlpha),
                    funnelColor(gradientColor, leakRgb, leakAlpha)
            );
        }
    }

    private int funnelColor(int baseArgb, int sourceRgb, float alphaMultiplier) {
        int rgb = textureGradient.get()
                ? ColorEffects.mixRgb(sourceRgb, baseArgb & 0x00FFFFFF, 0.58f)
                : sourceRgb;
        return ColorEffects.argbWithBaseAlpha(baseArgb, rgb, alphaMultiplier);
    }

    private int colorForParticle(Particle particle, int index) {
        return particleColorAtPhase(particleColorPhase(particle, index));
    }

    private int gradientColorForParticle(Particle particle, int index) {
        if (!textureGradient.get()) {
            return colorForParticle(particle, index);
        }
        if (animatedColorMode() == AnimatedRenderColors.Mode.STATIC) {
            return color2.getArgb();
        }
        int offset = colorSpread.get();
        if (offset == 0) {
            offset = 180;
        }
        return particleColorAtPhase(particleColorPhase(particle, index) + offset);
    }

    private int particleColorPhase(Particle particle, int index) {
        return colorPhase.get()
                + Math.round(index * colorSpread.get() / 90.0f)
                + Math.round(particle.visualPhase * 57.29578f);
    }

    private int particleColorAtPhase(int phase) {
        return AnimatedRenderColors.resolve(
                animatedColorMode(),
                colorSpeed.get(),
                phase,
                color.getArgb(),
                color2.getArgb(),
                true
        );
    }

    private void addTexturedBillboardGradient(MeshBuilder mesh, double cx, double cy, double cz,
                                              float size, Quaternionf camRot, float rollRadians,
                                              int startArgb, int endArgb) {
        if (!textureGradient.get()) {
            addBillboardQuad(mesh, cx, cy, cz, size, camRot, rollRadians, startArgb);
            return;
        }
        float radians = (float) Math.toRadians(textureGradientAngle.get());
        float dx = (float) Math.cos(radians);
        float dy = (float) Math.sin(radians);
        float denom = Math.max(1.0e-4f, Math.abs(dx) + Math.abs(dy));
        addBillboardQuadGradient(mesh, cx, cy, cz, size, camRot, rollRadians,
                gradientCorner(startArgb, endArgb, -1.0f, -1.0f, dx, dy, denom),
                gradientCorner(startArgb, endArgb, 1.0f, -1.0f, dx, dy, denom),
                gradientCorner(startArgb, endArgb, 1.0f, 1.0f, dx, dy, denom),
                gradientCorner(startArgb, endArgb, -1.0f, 1.0f, dx, dy, denom));
    }

    private void addTexturedBillboardRectGradient(MeshBuilder mesh, double cx, double cy, double cz,
                                                  float halfWidth, float halfHeight, Quaternionf camRot,
                                                  float rollRadians, int startArgb, int endArgb) {
        if (!textureGradient.get()) {
            addBillboardRect(mesh, cx, cy, cz, halfWidth, halfHeight, camRot, rollRadians, startArgb);
            return;
        }
        float radians = (float) Math.toRadians(textureGradientAngle.get());
        float dx = (float) Math.cos(radians);
        float dy = (float) Math.sin(radians);
        float denom = Math.max(1.0e-4f, Math.abs(dx) + Math.abs(dy));
        addBillboardRectGradient(mesh, cx, cy, cz, halfWidth, halfHeight, camRot, rollRadians,
                gradientCorner(startArgb, endArgb, -1.0f, -1.0f, dx, dy, denom),
                gradientCorner(startArgb, endArgb, 1.0f, -1.0f, dx, dy, denom),
                gradientCorner(startArgb, endArgb, 1.0f, 1.0f, dx, dy, denom),
                gradientCorner(startArgb, endArgb, -1.0f, 1.0f, dx, dy, denom));
    }

    private static int gradientCorner(int startArgb, int endArgb, float x, float y,
                                      float dx, float dy, float denom) {
        float t = Math.clamp(0.5f + 0.5f * ((x * dx + y * dy) / denom), 0.0f, 1.0f);
        return AnimatedRenderColors.mixArgb(startArgb, endArgb, t);
    }

    private boolean usesSecondaryColor() {
        return AnimatedRenderColors.usesSecondary(animatedColorMode());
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

    private int funnelTintRgb() {
        if (funnelTintSyncTheme.get()) {
            return Theme.theme().accent() & 0x00FFFFFF;
        }
        return funnelTintColor.getArgb() & 0x00FFFFFF;
    }

    private boolean isFunnelTintControlsVisible() {
        return isFunnelMode() && funnelTintMode.get() != ColorBlendMode.ORIGINAL;
    }

    private boolean isManualFunnelTintVisible() {
        return isFunnelTintControlsVisible() && !funnelTintSyncTheme.get();
    }

    private boolean isFunnelMode() {
        return mode.get() == Mode.FUNNEL;
    }

    private boolean isBubbleMode() {
        return mode.get() == Mode.AIR_BUBBLES;
    }

    private boolean isDashMode() { return mode.get() == Mode.DASH_LINES; }

    private boolean isSpriteMode() { return mode.get() == Mode.SPRITES; }

    private boolean isLegacyMode() { return !isDashMode() && !isSpriteMode(); }

    private enum Mode implements EnumValue.AliasProvider {
        QUADS,
        AIR_BUBBLES,
        FUNNEL,
        SPRITES,
        DASH_LINES;

        @Override
        public List<String> aliases() {
            return switch (this) {
                case AIR_BUBBLES -> List.of("AirBubbles");
                case QUADS -> List.of("Quads");
                case FUNNEL -> List.of("Funnel");
                case SPRITES -> List.of("Particles", "Sprites");
                case DASH_LINES -> List.of("Dash Lines", "DashLines");
            };
        }
    }

    private static final class Particle {
        private final long spawnMs;
        private final long lifeMs;
        private final float size;
        private final float visualPhase;
        private final float eyeSpin;
        private final float distortionSpin;
        private final ParticleKinematics kinematics = new ParticleKinematics();

        private Particle(double px, double py, double pz,
                         double motionX, double motionY, double motionZ,
                         double rotationX, double rotationY, double rotationZ,
                         long lifeMs, float size,
                         float visualPhase, float eyeSpin, float distortionSpin) {
            kinematics.resetPosition(px, py, pz);
            kinematics.resetRotation(0.0, 0.0, 0.0);
            kinematics.setVelocity(motionX, motionY, motionZ);
            kinematics.setAngularVelocity(rotationX, rotationY, rotationZ);
            this.spawnMs = System.currentTimeMillis();
            this.lifeMs = Math.max(1L, lifeMs);
            this.size = size;
            this.visualPhase = visualPhase;
            this.eyeSpin = eyeSpin;
            this.distortionSpin = distortionSpin;
        }

        private void tick() {
            kinematics.advance(PARTICLE_SIMULATION.linearDrag(), PARTICLE_SIMULATION.angularDrag());
        }

        private double interpolatedX(float tickDelta) {
            return kinematics.interpolatedX(tickDelta);
        }

        private double interpolatedY(float tickDelta) {
            return kinematics.interpolatedY(tickDelta);
        }

        private double interpolatedZ(float tickDelta) {
            return kinematics.interpolatedZ(tickDelta);
        }

        private double interpolatedRotationX(float tickDelta) {
            return kinematics.interpolatedRotationX(tickDelta);
        }

        private double interpolatedRotationY(float tickDelta) {
            return kinematics.interpolatedRotationY(tickDelta);
        }

        private double interpolatedRotationZ(float tickDelta) {
            return kinematics.interpolatedRotationZ(tickDelta);
        }

        private float alpha() {
            return alpha(System.currentTimeMillis());
        }

        private float alpha(long nowMs) {
            long age = nowMs - spawnMs;
            if (age <= 0L) {
                return 0.0f;
            }
            if (age < ALPHA_ANIM_MS) {
                return Easing.SMOOTHSTEP.applyClampedIeee(age / (float) ALPHA_ANIM_MS);
            }
            if (age < lifeMs) {
                return 1.0f;
            }
            float fade = 1.0f - (age - lifeMs) / (float) ALPHA_ANIM_MS;
            return Easing.SMOOTHSTEP.applyClampedIeee(Math.clamp(fade, 0.0f, 1.0f));
        }

        private float funnelAlpha() {
            long age = ageMs();
            if (age <= 0L) {
                return 0.0f;
            }

            float appear = Easing.OUT_CUBIC.applyClampedIeee(age / 720.0f);
            float disappear = 1.0f;
            if (age > lifeMs) {
                disappear = 1.0f - Easing.IN_CUBIC.applyClampedIeee((age - lifeMs) / (float) ALPHA_ANIM_MS);
            }

            float breath = 0.88f + 0.12f * (float) Math.sin(age * 0.0032f + visualPhase);
            return ScalarInterpolation.clampUnitIeee(appear * disappear * breath);
        }

        private float funnelScale() {
            long age = ageMs();
            float appear = Easing.OUT_CUBIC.applyClampedIeee(age / 900.0f);
            float disappear = 1.0f;
            if (age > lifeMs) {
                disappear = 1.0f - Easing.SMOOTHSTEP.applyClampedIeee((age - lifeMs) / (float) ALPHA_ANIM_MS);
            }

            float open = ScalarInterpolation.lerpClampedNativePrecision(0.68f, 1.04f, appear);
            float close = ScalarInterpolation.lerpClampedNativePrecision(0.82f, 1.0f, disappear);
            return open * close;
        }

        private long ageMs() {
            return System.currentTimeMillis() - spawnMs;
        }

        private long ageMs(long nowMs) {
            return nowMs - spawnMs;
        }

        private float lifeProgress() {
            return ScalarInterpolation.clampUnitIeee(ageMs() / (float) Math.max(1L, lifeMs));
        }

        private float lifeProgress(long ageMs) {
            return ScalarInterpolation.clampUnitIeee(ageMs / (float) Math.max(1L, lifeMs));
        }

        private boolean isExpired() {
            return System.currentTimeMillis() - spawnMs >= lifeMs + ALPHA_ANIM_MS;
        }

        private boolean isExpired(long nowMs) {
            return nowMs - spawnMs >= lifeMs + ALPHA_ANIM_MS;
        }
    }
}
