/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.CommonSetting;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.render.effects.mask.WorldPostProcessMasks;
import combatant.client.render.effects.shockwave.WorldJumpShockwaves;
import combatant.client.render.effects.shockwave.DistortionRippleBatch;
import combatant.client.render.effects.shockwave.RippleAnimation;
import combatant.client.render.effects.shockwave.RiftBatch;
import combatant.client.render.effects.shockwave.RiftGeometry;
import combatant.client.render.engine.TextureStorage;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.render.engine.math.ColorMath;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.WorldSpriteEffects;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.world.VanillaBeforeTranslucentPass;
import combatant.client.util.time.Timer;
import java.util.*;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

@ModuleInfo(
        id = "jumpcircles",
        displayName = "JumpCircles",
        category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.jumpcircles.description")
public class JumpCircles extends Module implements WorldRenderContributions.PostEffects, WorldRenderContributions.PostEffectOverlay {
    private static final BooleanGroupValue.Member OPTION_WARP = BooleanGroupValue.Member.of("warp", true);
    private static final BooleanGroupValue.Member OPTION_GLOW = BooleanGroupValue.Member.of("glow", true);
    private static final BooleanGroupValue.Member OPTION_TINT = BooleanGroupValue.Member.of("tint", true);
    private static final BooleanGroupValue.Member OPTION_SPARKS = BooleanGroupValue.Member.of("sparks", true);
    private static final int MAX_CIRCLES = 64;
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId("mode") private final EnumValue<CircleMode> mode =
            new EnumValue<>("jumpCirclesMode", CircleMode.SHOCKWAVE, CircleMode.values());
    // Exactly one visual treatment is active at a time. Only REFRACTION needs a scene post-pass.
    @SettingId("texture_effect") private final EnumValue<TextureEffect> textureEffect = new EnumValue<>("jumpCirclesTextureEffect", TextureEffect.CLASSIC, TextureEffect.values()).visibleWhen(() -> !isPostProcessMode());
    @SettingId("texture_intensity") private final NumberValue<Float> textureIntensity = new NumberValue<Float>("jumpCirclesTextureIntensity", 0.85f, 0.0f, 2.0f).visibleWhen(() -> !isPostProcessMode() && textureEffect.get() != TextureEffect.CLASSIC);
    @SettingId("ease_out") private final BooleanValue easeOut = new BooleanValue("jumpCirclesEaseOut", true).visibleWhen(this::isLegacyMode);
    @SettingId("rotate_speed") private final NumberValue<Float> rotateSpeed = new NumberValue<Float>("jumpCirclesRotateSpeed", 2f, 0.5f, 5f).visibleWhen(this::isLegacyMode);
    @CommonSetting("render.scale") @SettingId("circle_scale") private final NumberValue<Float> circleScale = new NumberValue<Float>("jumpCirclesCircleScale", 1f, 0.5f, 5f).visibleWhen(() -> !isPostProcessMode());
    @SettingId("pulse_max_size") private final NumberValue<Float> pulseMaxSize = new NumberValue<Float>("jumpCirclesPulseMaxSize", 2.5f, 1.0f, 3.0f).visibleWhen(this::isPulseMode);
    @SettingId("pulse_lifetime") private final NumberValue<Integer> pulseLifetime = new NumberValue<Integer>("jumpCirclesPulseLifetime", 1000, 500, 5000).visibleWhen(this::isPulseMode);
    @SettingId("only_self") private final BooleanValue onlySelf = new BooleanValue("jumpCirclesOnlySelf", false);
    @CommonSetting("render.depth_test") @SettingId("depth_test") private final BooleanValue depthTest = new BooleanValue("jumpCirclesDepthTest", true);
    @SettingId("shock_radius") private final NumberValue<Float> shockRadius = new NumberValue<Float>("jumpCirclesShockRadius", 1.5f, 0.5f, 2.5f).visibleWhen(this::isShockwaveMode);
    @SettingId("shock_width") private final NumberValue<Float> shockWidth = new NumberValue<Float>("jumpCirclesShockWidth", 1.0f, 0.05f, 1.5f).visibleWhen(this::isShockwaveMode);
    @SettingId("shock_strength") private final NumberValue<Float> shockStrength = new NumberValue<Float>("jumpCirclesShockStrength", 2.0f, 0.1f, 2.0f).visibleWhen(this::isShockwaveMode);
    @SettingId("shock_expand") private final NumberValue<Integer> shockExpandMs = new NumberValue<Integer>("jumpCirclesShockExpand", 800, 100, 800).visibleWhen(this::isShockwaveMode);
    @SettingId("shock_fade") private final NumberValue<Integer> shockFadeMs = new NumberValue<Integer>("jumpCirclesShockFade", 1500, 200, 1500).visibleWhen(this::isShockwaveMode);
    @SettingId("ripple_lifetime") private final NumberValue<Integer> rippleLifetime = new NumberValue<Integer>("jumpCirclesRippleLifetime", 1950, 500, 5000).visibleWhen(this::isRippleMode);
    @SettingId("ripple_size") private final NumberValue<Float> rippleSize = new NumberValue<Float>("jumpCirclesRippleSize", 1.0f, 0.5f, 3.0f).visibleWhen(this::isRippleMode);
    @SettingId("ripple_easing") private final EnumValue<RippleAnimation.Easing> rippleEasing = new EnumValue<>("jumpCirclesRippleEasing", RippleAnimation.Easing.ELASTIC, RippleAnimation.Easing.values()).visibleWhen(this::isRippleMode);
    @SettingId("ripple_strength") private final NumberValue<Float> rippleStrength = new NumberValue<Float>("jumpCirclesRippleStrength", 3.0f, 0.2f, 3.0f).visibleWhen(this::isRippleMode);
    @SettingId("ripple_thickness") private final NumberValue<Float> rippleThickness = new NumberValue<Float>("jumpCirclesRippleThickness", 0.6f, 0.3f, 0.8f).visibleWhen(this::isRippleMode);
    @SettingId("ripple_saturation") private final NumberValue<Float> rippleSaturation = new NumberValue<Float>("jumpCirclesRippleSaturation", 1.0f, -1.0f, 1.0f).visibleWhen(this::isRippleMode);
    @SettingId("ripple_effects") private final BooleanGroupValue rippleEffects = new BooleanGroupValue("ripple_effects", List.of(OPTION_WARP, OPTION_GLOW, OPTION_TINT))
            .legacyKey(OPTION_WARP, "jumpCirclesRippleWarp")
            .legacyKey(OPTION_GLOW, "jumpCirclesRippleGlow")
            .legacyKey(OPTION_TINT, "jumpCirclesRippleTint").visibleWhen(this::isRippleMode);
    @SettingId("ripple_warp_strength") private final NumberValue<Float> rippleWarpStrength = new NumberValue<Float>("jumpCirclesRippleWarpStrength", 0.9f, 0.1f, 2.0f).visibleWhen(() -> isRippleMode() && rippleEffects.get(OPTION_WARP));
    @SettingId("ripple_chromatic") private final NumberValue<Float> rippleChromatic = new NumberValue<Float>("jumpCirclesRippleChromatic", 0.0f, 0.0f, 1.0f).visibleWhen(this::isRippleMode);
    @SettingId("ripple_glow_height") private final NumberValue<Float> rippleGlowHeight = new NumberValue<Float>("jumpCirclesRippleGlowHeight", 0.45f, 0.15f, 0.45f).visibleWhen(this::hasRippleGlow);
    @SettingId("ripple_glow_width") private final NumberValue<Float> rippleGlowWidth = new NumberValue<Float>("jumpCirclesRippleGlowWidth", 0.30f, 0.10f, 0.30f).visibleWhen(this::hasRippleGlow);
    @SettingId("ripple_glow_tint") private final NumberValue<Float> rippleGlowTint = new NumberValue<Float>("jumpCirclesRippleGlowTint", 1.0f, 0.30f, 1.0f).visibleWhen(this::hasRippleGlow);
    @SettingId("ripple_glow_alpha") private final NumberValue<Float> rippleGlowAlpha = new NumberValue<Float>("jumpCirclesRippleGlowAlpha", 0.80f, 0.20f, 0.80f).visibleWhen(this::hasRippleGlow);
    @SettingId("ripple_tint_strength") private final NumberValue<Float> rippleTintStrength = new NumberValue<Float>("jumpCirclesRippleTintStrength", 1.0f, 0.0f, 1.0f).visibleWhen(() -> isRippleMode() && rippleEffects.get(OPTION_TINT));
    @SettingId("rift_lifetime") private final NumberValue<Integer> riftLifetime = new NumberValue<Integer>("jumpCirclesRiftLifetime", 1950, 500, 5000).visibleWhen(this::isRiftMode);
    @SettingId("rift_size") private final NumberValue<Float> riftSize = new NumberValue<Float>("jumpCirclesRiftSize", 1.0f, 0.5f, 3.0f).visibleWhen(this::isRiftMode);
    @SettingId("rift_branches") private final NumberValue<Integer> riftBranches = new NumberValue<Integer>("jumpCirclesRiftBranches", 10, 4, 16).visibleWhen(this::isRiftMode);
    @SettingId("rift_chaos") private final NumberValue<Float> riftChaos = new NumberValue<Float>("jumpCirclesRiftChaos", 1.0f, 0.3f, 2.0f).visibleWhen(this::isRiftMode);
    @SettingId("rift_width") private final NumberValue<Float> riftWidth = new NumberValue<Float>("jumpCirclesRiftWidth", 1.0f, 0.5f, 2.0f).visibleWhen(this::isRiftMode);
    @SettingId("rift_effects") private final BooleanGroupValue riftEffects = new BooleanGroupValue("rift_effects", List.of(OPTION_GLOW, OPTION_SPARKS))
            .legacyKey(OPTION_GLOW, "jumpCirclesRiftGlow")
            .legacyKey(OPTION_SPARKS, "jumpCirclesRiftSparks").visibleWhen(this::isRiftMode);
    @SettingId("rift_glow_strength") private final NumberValue<Float> riftGlowStrength = new NumberValue<Float>("jumpCirclesRiftGlowStrength", 1.0f, 0.1f, 2.5f).visibleWhen(this::hasRiftGlow);
    @SettingId("rift_glow_height") private final NumberValue<Float> riftGlowHeight = new NumberValue<Float>("jumpCirclesRiftGlowHeight", 0.30f, 0.10f, 1.0f).visibleWhen(this::hasRiftGlow);
    @SettingId("rift_white_core") private final NumberValue<Float> riftWhiteCore = new NumberValue<Float>("jumpCirclesRiftWhiteCore", 1.0f, 0.0f, 1.0f).visibleWhen(this::isRiftMode);
    @SettingId("rift_refraction") private final NumberValue<Float> riftRefraction = new NumberValue<Float>("jumpCirclesRiftRefraction", 0.0f, 0.0f, 1.0f).visibleWhen(this::isRiftMode);
    @CommonSetting("render.color_mode") @SettingId("color_mode") private final EnumValue<ColorMode> colorMode =
            new EnumValue<>("jumpCirclesColorMode", ColorMode.STATIC, ColorMode.values());
    @CommonSetting("render.color_speed") @SettingId("color_speed") private final NumberValue<Integer> colorSpeed = new NumberValue<Integer>("jumpCirclesColorSpeed", 18, 2, 54);
    @CommonSetting("render.primary_color") @SettingId("color") private final RGBAColorValue colorValue = new RGBAColorValue("jumpCirclesColor", "#FF55FFFF");
    @CommonSetting("render.secondary_color") @SettingId("color2") private final RGBAColorValue colorValue2 = new RGBAColorValue("jumpCirclesColor2", "#FFFF5555").visibleWhen(this::usesSecondaryColor);
    private final List<Circle> circles = new ArrayList<>();
    private final Map<UUID, PlayerGroundState> groundStates = new HashMap<>();
    private final Set<UUID> activeScratch = new HashSet<>();

    @Override
    public void onTick() {
        if (!isEnabled() || mc.level == null || mc.player == null) return;

        boolean selfOnly = onlySelf.get();
        Set<UUID> active = activeScratch;
        active.clear();

        for (Player pl : mc.level.players()) {
            if (selfOnly && pl != mc.player) continue;
            UUID id = pl.getUUID();
            active.add(id);

            PlayerGroundState state = groundStates.get(id);
            if (state == null) {
                state = new PlayerGroundState();
                groundStates.put(id, state);
            }
            boolean prevGround = state.grounded;
            boolean nowGround = pl.onGround();

            if (nowGround) {
                state.groundedX = pl.getX();
                state.groundedY = pl.getY();
                state.groundedZ = pl.getZ();
                state.hasGroundedPosition = true;
            }

            if (prevGround && !nowGround) {
                double groundedX = state.hasGroundedPosition ? state.groundedX : pl.getX();
                double groundedY = state.hasGroundedPosition ? state.groundedY : pl.getY();
                double groundedZ = state.hasGroundedPosition ? state.groundedZ : pl.getZ();
                if (Transition.rising(pl.getDeltaMovement().y, pl.getY(), groundedY)) {
                    circles.add(new Circle(
                            new Vec3(groundedX, resolveSurfaceY(groundedX, groundedY, groundedZ), groundedZ),
                            new Timer(), java.util.concurrent.ThreadLocalRandom.current().nextFloat() * 6.2831855f
                    ));
                }
            }
            state.grounded = nowGround;
        }

        Iterator<UUID> iterator = groundStates.keySet().iterator();
        while (iterator.hasNext()) {
            if (!active.contains(iterator.next())) iterator.remove();
        }
        long lifetime = lifetimeMs();
        for (int i = circles.size() - 1; i >= 0; i--) {
            if (circles.get(i).timer.passedMs(lifetime)) {
                circles.remove(i);
            }
        }
        if (circles.size() > MAX_CIRCLES) {
            circles.subList(0, circles.size() - MAX_CIRCLES).clear();
        }
    }

    static final class Transition {
        private Transition() {
        }

        static boolean rising(double motionY, double playerY, double groundedY) {
            return motionY > 0.0 || playerY - groundedY > 0.02;
        }
    }

    private static final class PlayerGroundState {
        private double groundedX;
        private double groundedY;
        private double groundedZ;
        private boolean hasGroundedPosition;
        private boolean grounded;
    }

    private double resolveSurfaceY(double x, double y, double z) {
        if (mc.level == null) return y + 0.01;

        BlockPos base = BlockPos.containing(x, y, z);
        double localX = x - base.getX();
        double localZ = z - base.getZ();
        double best = Double.NEGATIVE_INFINITY;

        for (int blockY = base.getY() + 1; blockY >= base.getY() - 2; blockY--) {
            BlockPos pos = new BlockPos(base.getX(), blockY, base.getZ());
            BlockState state = mc.level.getBlockState(pos);
            VoxelShape shape = state.getShape(mc.level, pos);
            for (AABB box : shape.toAabbs()) {
                if (localX < box.minX || localX > box.maxX || localZ < box.minZ || localZ > box.maxZ) continue;
                double top = pos.getY() + box.maxY;
                boolean sameSurface = Math.abs(top - y) <= 0.01;
                boolean snowSurface = state.is(Blocks.SNOW) && top >= y - 0.01 && top <= y + 0.13;
                if ((sameSurface || snowSurface) && top > best) best = top;
            }
        }

        return (best == Double.NEGATIVE_INFINITY ? y : best) + 0.01;
    }

    @Override
    public void onDisable() {
        clearCircles();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        clearCircles();
    }

    private void clearCircles() {
        circles.clear();
        groundStates.clear();
        activeScratch.clear();
        WorldJumpShockwaves.clear();
    }

    @Override
    public void prepareWorldEffects(float tickDelta) {
        if (!isEnabled() || mc.level == null || mc.player == null || circles.isEmpty()) return;
        if (isRiftMode()) {
            submitRifts();
            return;
        }
        if (isRippleMode()) {
            submitRipples();
            return;
        }
        if (textureEffect.get() == TextureEffect.REFRACTION && !isPostProcessMode()) {
            submitTextureRefraction();
            return;
        }
        if (!isShockwaveMode()) return;

        int submitted = 0;
        long expand = shockExpandMs.get();
        long fade = shockFadeMs.get();
        long total = Math.max(1L, expand + fade);
        boolean useDepth = depthTest.get();

        for (Circle circle : circles) {
            if (submitted >= 12) break;
            long age = circle.timer.getPassedTimeMs();
            if (age < 0L || age >= total) continue;

            float radius;
            float envelope;
            if (age < expand) {
                float p = Math.clamp(age / (float) Math.max(1L, expand), 0.0f, 1.0f);
                float eased = 1.0f - (float) Math.pow(1.0f - p, 3.0);
                radius = shockRadius.get() * eased;
                envelope = eased;
            } else {
                float p = Math.clamp((age - expand) / (float) Math.max(1L, fade), 0.0f, 1.0f);
                radius = shockRadius.get() * (1.0f + p * 0.18f);
                float remaining = 1.0f - p;
                envelope = remaining * remaining;
            }

            if (radius <= 0.001f || envelope <= 0.001f) continue;
            float progress = Math.clamp(age / (float) total, 0.0f, 1.0f);
            float thickness = shockWidth.get() * (1.0f - 0.5f * progress);
            int color = ColorMath.scaleAlpha(getColorArgb(submitted * 41), envelope);
            WorldJumpShockwaves.submit(
                    circle.pos,
                    radius,
                    thickness,
                    color,
                    shockStrength.get() * envelope,
                    useDepth
            );
            submitted++;
        }
    }

    private void submitRipples() {
        float footprint = rippleSize.get() * 0.75f;
        float width = Math.max(0.15f, footprint * rippleThickness.get() * 0.5f);
        var settings = new DistortionRippleBatch.Settings(
                rippleEffects.get(OPTION_WARP) ? rippleWarpStrength.get() * 0.01f : 0.0f,
                1.0f + rippleSaturation.get(), rippleEffects.get(OPTION_TINT) ? rippleTintStrength.get() : 0.0f,
                rippleEffects.get(OPTION_GLOW) ? rippleGlowHeight.get() * 1.6f : 0.0f,
                rippleGlowWidth.get(), rippleGlowTint.get(), rippleGlowAlpha.get(),
                rippleChromatic.get(), depthTest.get());
        List<DistortionRippleBatch.Ripple> ripples = new ArrayList<>(DistortionRippleBatch.MAX_RIPPLES);
        float colorPhase = 0.0f;
        for (int i = circles.size() - 1; i >= 0 && ripples.size() < DistortionRippleBatch.MAX_RIPPLES; i--) {
            Circle circle = circles.get(i);
            float progress = circle.timer.getPassedTimeMs() / (float) rippleLifetime.get();
            if (progress <= 0.0f || progress >= 1.0f) continue;
            float envelope = RippleAnimation.envelope(progress);
            float radius = footprint * RippleAnimation.radius(progress, rippleEasing.get());
            if (envelope <= 0.001f || radius <= 0.001f) continue;
            float height = footprint * settings.glowHeight() * envelope;
            float wallHalf = Math.max(width * 1.6f, footprint * 0.10f) * settings.glowWidth();
            float extent = radius + Math.max(width, wallHalf * 2.3f + footprint * 0.07f) + 0.05f;
            Vec3 center = circle.pos;
            if (!Renderer3D.Culling.isInFrustum(center.x - extent, center.y - 0.04, center.z - extent,
                    center.x + extent, center.y + height + 0.04, center.z + extent)) continue;
            int phase = (int) colorPhase;
            ripples.add(new DistortionRippleBatch.Ripple(center, radius, width, footprint,
                    envelope, 0.018f * rippleStrength.get() * envelope, circle.seed,
                    getColorArgb(phase), getColorArgb(phase + 90),
                    getColorArgb(phase + 180), getColorArgb(phase + 270)));
            colorPhase += 45.0f * (1.0f - progress);
        }
        WorldJumpShockwaves.submitRipples(ripples, settings);
    }

    private void submitRifts() {
        float radius = riftSize.get() * 0.75f;
        float extent = RiftGeometry.extent(radius, riftChaos.get(), riftWidth.get());
        float height = riftEffects.get(OPTION_GLOW) ? radius * riftGlowHeight.get() * 1.2f : 0.0f;
        var settings = new RiftBatch.Settings(riftBranches.get(), riftChaos.get(), riftWidth.get(),
                riftEffects.get(OPTION_GLOW) ? riftGlowStrength.get() : 0.0f, height,
                riftWhiteCore.get(), riftEffects.get(OPTION_SPARKS), riftRefraction.get(), depthTest.get());
        List<RiftBatch.Rift> rifts = new ArrayList<>(RiftBatch.MAX_RIFTS);
        float colorPhase = 0.0f;
        for (int i = circles.size() - 1; i >= 0 && rifts.size() < RiftBatch.MAX_RIFTS; i--) {
            Circle circle = circles.get(i);
            long age = circle.timer.getPassedTimeMs();
            float progress = age / (float) riftLifetime.get();
            if (progress <= 0.0f || progress >= 1.0f) continue;
            float envelope = RiftGeometry.envelope(progress);
            if (envelope <= 0.001f) continue;
            Vec3 center = circle.pos;
            if (!Renderer3D.Culling.isInFrustum(center.x - extent, center.y - 0.04, center.z - extent,
                    center.x + extent, center.y + height + 0.04, center.z + extent)) continue;
            int phase = (int) colorPhase;
            rifts.add(new RiftBatch.Rift(center, radius, progress, envelope, circle.seed,
                    age * 0.001f, getColorArgb(phase), getColorArgb(phase + 90),
                    getColorArgb(phase + 180), getColorArgb(phase + 270)));
            colorPhase += 45.0f * (1.0f - progress);
        }
        WorldJumpShockwaves.submitRifts(rifts, settings);
    }

    private void submitTextureRefraction() {
        boolean pulse = isPulseMode();
        boolean useDepth = depthTest.get();
        float intensity = textureIntensity.get();
        if (intensity <= 0.001f) return;
        // Strength is linear in the premultiplied mask and decoded in the compositor.
        float strength = Math.clamp(intensity * 0.70f, 0.0f, 1.0f);
        Identifier texture = resolveTexture();

        for (int i = circles.size() - 1; i >= 0; i--) {
            Circle circle = circles.get(i);
            long age = circle.timer.getPassedTimeMs();
            float half = pulse ? pulseHalfSize(age) : legacyHalfSize(age);
            float opacity = pulse ? pulseAlpha(Math.clamp(age / (float) pulseLifetime.get(), 0f, 1f))
                    : 1.0f - age / 6000.0f;
            if (half <= 0.001f || opacity <= 0.003f || !circleVisible(circle.pos, half)) continue;
            float angle = pulse ? 0.0f : legacyAngle(half);
            submitRefractionQuad(texture, circle.pos, half, angle, strength,
                    Math.clamp(opacity, 0.0f, 1.0f), useDepth);
        }
    }

    private static void submitRefractionQuad(Identifier texture, Vec3 center, float half,
                                             float angleDeg, float strength, float opacity, boolean useDepth) {
        double radians = Math.toRadians(angleDeg);
        double rx = Math.cos(radians) * half;
        double rz = -Math.sin(radians) * half;
        double fx = Math.sin(radians) * half;
        double fz = Math.cos(radians) * half;
        WorldPostProcessMasks.distortionQuad(texture,
                new Vec3(center.x - rx + fx, center.y, center.z - rz + fz),
                new Vec3(center.x + rx + fx, center.y, center.z + rz + fz),
                new Vec3(center.x + rx - fx, center.y, center.z + rz - fz),
                new Vec3(center.x - rx - fx, center.y, center.z - rz - fz),
                strength, 0.18f, opacity, useDepth);
    }

    /** Circles are collected at the opaque/translucent boundary, not blended over water. */
    public boolean needsEarlyPass() {
        return isEnabled() && mc.level != null && mc.player != null && !circles.isEmpty();
    }

    public boolean needsEarlyShockwavePass() {
        return needsEarlyPass() && isPostProcessMode();
    }

    public void renderBeforeTranslucent(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!needsEarlyPass() || isPostProcessMode()) return;
        renderSpriteCircles(renderer);
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        // Early world submission is authoritative. Retain the legacy late path only for
        // preview paths which have no opaque-to-translucent interception.
        if (VanillaBeforeTranslucentPass.jumpCirclesRenderedEarly() || !needsEarlyPass() || isPostProcessMode()) return;
        renderSpriteCircles(renderer);
    }

    private void renderSpriteCircles(Renderer3D renderer) {

        TextureEffect effect = textureEffect.get();
        // Refraction distorts the scene behind this artwork, but never replaces
        // the artwork itself. Use the classic sprite batch for the visible quad.

        boolean useDepth = depthTest.get();
        RenderPipeline classic = useDepth ? WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE_LIQUID_IGNORE
                : WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE;
        RenderPipeline pipeline = WorldSpriteEffects.pipeline(effect.shaderMode, classic, useDepth);
        Renderer3D.DepthMode depthMode = useDepth ? Renderer3D.DepthMode.PRE_DEPTH : Renderer3D.DepthMode.NONE;
        MeshBuilder mesh = renderer.batchTextured(pipeline, resolveTexture(), depthMode);
        if (mesh == null) return;

        mesh.ensureCapacity(circles.size() * 4, circles.size() * 6);
        float intensity = effect.shaderMode.usesShader() ? textureIntensity.get() : 0.0f;
        WorldSpriteEffects.Parameters spriteParams = new WorldSpriteEffects.Parameters();
        boolean pulse = isPulseMode();
        for (int i = circles.size() - 1; i >= 0; i--) {
            Circle circle = circles.get(i);
            long age = circle.timer.getPassedTimeMs();
            float half = pulse ? pulseHalfSize(age) : legacyHalfSize(age);
            if (half <= 0.001f || !circleVisible(circle.pos, half)) continue;
            float opacity = pulse ? pulseAlpha(Math.clamp(age / (float) pulseLifetime.get(), 0f, 1f))
                    : 1f - age / 6000.0f;
            if (opacity <= 0.003f) continue;
            float angle = pulse ? 0.0f : legacyAngle(half);
            emitCircleQuad(mesh, circle.pos, half, angle, opacity, age * 0.001f, effect, intensity, spriteParams);
        }
    }

    private float legacyHalfSize(long age) {
        float t = (age * (easeOut.get() ? 2f : 1f)) / 5000f;
        return circleScale.get() - (float) Math.pow(1f - t, 4f);
    }

    private float legacyAngle(float half) {
        return half * rotateSpeed.get() * 1000f;
    }

    private float pulseHalfSize(long age) {
        float progress = Math.min(age / (float) pulseLifetime.get(), 1f);
        return progress >= 1f ? 0f : bounceOut(progress) * pulseMaxSize.get() * circleScale.get() * 0.5f;
    }

    private static boolean circleVisible(Vec3 center, float half) {
        double extent = half * 1.415 + 0.025;
        double minX = center.x - extent;
        double minY = center.y - 0.04;
        double minZ = center.z - extent;
        double maxX = center.x + extent;
        double maxY = center.y + 0.04;
        double maxZ = center.z + extent;
        return Renderer3D.Culling.isInFrustum(minX, minY, minZ, maxX, maxY, maxZ)
                && Renderer3D.Culling.isSectionVisible(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private void emitCircleQuad(MeshBuilder mesh, Vec3 center, float half, float angleDeg,
                                float alpha, float ageSeconds, TextureEffect effect, float intensity,
                                WorldSpriteEffects.Parameters spriteParams) {
        double radians = Math.toRadians(angleDeg);
        float cos = (float) Math.cos(radians);
        float sin = (float) Math.sin(radians);

        int c1 = ColorMath.scaleAlpha(getColorArgb(270), alpha);
        int c2 = ColorMath.scaleAlpha(getColorArgb(0), alpha);
        int c3 = ColorMath.scaleAlpha(getColorArgb(180), alpha);
        int c4 = ColorMath.scaleAlpha(getColorArgb(90), alpha);

        // One quad per circle; the shared sprite material handles shader parameter packing.
        double rx = cos * half, rz = -sin * half;
        double fx = sin * half, fz = cos * half;
        double cx = center.x, cy = center.y, cz = center.z;

        float phase = (float) (cx * 0.193 + cz * 0.367);
        spriteParams.configure(effect.shaderMode, ageSeconds, phase, intensity, false);
        mesh.ensureQuadCapacity();
        int i1 = WorldSpriteEffects.vertex(mesh, cx - rx + fx, cy, cz - rz + fz,
                0, 1, c1, spriteParams);
        int i2 = WorldSpriteEffects.vertex(mesh, cx + rx + fx, cy, cz + rz + fz,
                1, 1, c2, spriteParams);
        int i3 = WorldSpriteEffects.vertex(mesh, cx + rx - fx, cy, cz + rz - fz,
                1, 0, c3, spriteParams);
        int i4 = WorldSpriteEffects.vertex(mesh, cx - rx - fx, cy, cz - rz - fz,
                0, 0, c4, spriteParams);
        mesh.quad(i1, i2, i3, i4);
    }

    private boolean usesSecondaryColor() {
        return AnimatedRenderColors.usesSecondary(animatedColorMode());
    }

    private boolean isPulseMode() {
        return mode.get() == CircleMode.PULSE;
    }

    private boolean isShockwaveMode() {
        return mode.get() == CircleMode.SHOCKWAVE;
    }

    private boolean isRippleMode() {
        return mode.get() == CircleMode.DISTORTION_RIPPLE;
    }

    private boolean isPostProcessMode() {
        return isShockwaveMode() || isRippleMode() || isRiftMode();
    }

    private boolean isRiftMode() {
        return mode.get() == CircleMode.RIFT;
    }

    private boolean hasRiftGlow() {
        return isRiftMode() && riftEffects.get(OPTION_GLOW);
    }

    private boolean hasRippleGlow() {
        return isRippleMode() && rippleEffects.get(OPTION_GLOW);
    }

    private boolean isLegacyMode() {
        return mode.get() == CircleMode.DEFAULT || mode.get() == CircleMode.BUBBLE;
    }

    private long lifetimeMs() {
        if (isShockwaveMode()) return shockExpandMs.get() + shockFadeMs.get();
        if (isRippleMode()) return rippleLifetime.get();
        if (isRiftMode()) return riftLifetime.get();
        return isPulseMode() ? pulseLifetime.get() : (easeOut.get() ? 5000L : 6000L);
    }

    private int getColorArgb(int count) {
        return AnimatedRenderColors.resolve(
                animatedColorMode(),
                colorSpeed.get(),
                count,
                colorValue.getArgb(),
                colorValue2.getArgb()
        );
    }

    private AnimatedRenderColors.Mode animatedColorMode() {
        return switch (colorMode.get()) {
            case RAINBOW -> AnimatedRenderColors.Mode.RAINBOW;
            case LIGHT_RAINBOW -> AnimatedRenderColors.Mode.LIGHT_RAINBOW;
            case SKY -> AnimatedRenderColors.Mode.SKY;
            case FADE -> AnimatedRenderColors.Mode.FADE;
            case DOUBLE_COLOR -> AnimatedRenderColors.Mode.DOUBLE_COLOR;
            case ANALOGOUS -> AnimatedRenderColors.Mode.ANALOGOUS;
            case THEME -> AnimatedRenderColors.Mode.THEME;
            case STATIC -> AnimatedRenderColors.Mode.STATIC;
        };
    }

    private Identifier resolveTexture() {
        return switch (mode.get()) {
            case BUBBLE -> TextureStorage.BUBBLE;
            case PULSE -> TextureStorage.JUMP_CIRCLE;
            case DEFAULT, SHOCKWAVE, DISTORTION_RIPPLE, RIFT -> TextureStorage.DEFAULT_CIRCLE;
        };
    }

    private float pulseAlpha(float progress) {
        final float fadeInDuration = 0.15f;
        final float glowStart = 0.65f;
        final float fadeOutStart = 0.85f;
        float alpha;

        if (progress < fadeInDuration) {
            alpha = progress / fadeInDuration;
        } else if (progress >= fadeOutStart) {
            float fadeOutProgress = (progress - fadeOutStart) / (1f - fadeOutStart);
            alpha = 1f - fadeOutProgress;
            if (progress > glowStart) {
                float glowProgress = (progress - glowStart) / (fadeOutStart - glowStart);
                float glowPulse = (float) (Math.sin(glowProgress * Math.PI * 3) * 0.3 + 0.3);
                alpha += glowPulse * (1f - fadeOutProgress);
            }
        } else if (progress > glowStart) {
            float glowProgress = (progress - glowStart) / (fadeOutStart - glowStart);
            float glowPulse = (float) (Math.sin(glowProgress * Math.PI * 3) * 0.3 + 0.3);
            alpha = 1f + glowPulse;
        } else {
            alpha = 1f;
        }

        return Math.max(0f, Math.min(1f, alpha));
    }

    private float bounceOut(float value) {
        float n1 = 7.5625f;
        float d1 = 2.75f;
        if (value < 1.0f / d1) {
            return n1 * value * value;
        } else if (value < 2.0f / d1) {
            value -= 1.5f / d1;
            return n1 * value * value + 0.75f;
        } else if (value < 2.5f / d1) {
            value -= 2.25f / d1;
            return n1 * value * value + 0.9375f;
        } else {
            value -= 2.625f / d1;
            return n1 * value * value + 0.984375f;
        }
    }

    private enum TextureEffect {
        CLASSIC(WorldSpriteEffects.Mode.CLASSIC),
        FRESNEL(WorldSpriteEffects.Mode.FRESNEL),
        ENERGY_SWEEP(WorldSpriteEffects.Mode.ENERGY_SWEEP),
        CHROMATIC(WorldSpriteEffects.Mode.CHROMATIC),
        // Only the actual scene distortion still uses WorldPostProcessMasks.
        REFRACTION(WorldSpriteEffects.Mode.CLASSIC);

        private final WorldSpriteEffects.Mode shaderMode;

        TextureEffect(WorldSpriteEffects.Mode shaderMode) {
            this.shaderMode = shaderMode;
        }
    }

    private enum CircleMode {
        SHOCKWAVE,
        DEFAULT,
        BUBBLE,
        PULSE,
        DISTORTION_RIPPLE,
        RIFT
    }

    private enum ColorMode implements EnumValue.AliasProvider {
        STATIC,
        RAINBOW,
        LIGHT_RAINBOW,
        SKY,
        FADE,
        DOUBLE_COLOR,
        ANALOGOUS,
        THEME;

        @Override
        public List<String> aliases() {
            return switch (this) {
                case LIGHT_RAINBOW -> List.of("LightRainbow");
                case DOUBLE_COLOR -> List.of("DoubleColor");
                case THEME -> List.of("Theme");
                default -> List.of();
            };
        }
    }

    private record Circle(Vec3 pos, Timer timer, float seed) {
    }
}
