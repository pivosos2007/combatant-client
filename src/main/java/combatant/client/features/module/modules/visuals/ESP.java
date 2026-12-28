/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingPicker;
import combatant.client.config.SettingId;
import combatant.client.config.CommonSetting;

import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.hud.HudPlacement;
import combatant.client.render.engine.hud.HudAnchor;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import combatant.client.render.engine.world.WorldRenderContributions;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.config.values.*;
import combatant.client.render.engine.hud.HudRenderSpace;
import combatant.client.features.module.*;
import combatant.client.features.module.Module;
import combatant.client.features.module.modules.combat.Hitbox;
import combatant.client.features.playermodel.PlayerModelGpuRenderer;
import combatant.client.features.relations.CategoryService;
import combatant.client.features.relations.CategoryType;
import combatant.client.mixins.accessors.EntityRenderManagerAccessor;
import combatant.client.mixins.accessors.EntityRendererAccessor;
import combatant.client.mixins.accessors.LevelRendererAccessor;
import combatant.client.render.ShaderEspRenderContext;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.runtime.animation.clock.FrameAnimationClock.VisualSource;
import combatant.client.util.FastFps;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.pipeline.postprocess.ShaderEspPipelines;
import combatant.client.render.engine.postprocess.PostProcessBackendResourceOwner;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.postprocess.impl.SeparableMaskBlurComputeBackend;
import combatant.client.render.engine.postprocess.impl.MaskBlurPlan;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.renderer.GlowSurfaces;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.ui.UiRenderDispatcher;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.context.UiFlushReason;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.uniform.impl.ShaderEspBlurUniforms;
import combatant.client.render.engine.uniform.impl.ShaderEspGradientUniforms;
import combatant.client.render.engine.uniform.impl.ShaderEspSmokeUniforms;
import combatant.client.render.helpers.MatteHudStyle;
import combatant.client.render.helpers.ScreenSpaceOverlay2D;
import combatant.client.util.player.PlayerHealthResolver;
import combatant.client.util.text.FastFormat;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

@ModuleInfo(id = "esp", displayName = "ESP", aliases = {"wallhack", "wh", "outline"}, category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.ESP,
        description = "module.esp.description")
@HudPlacement(value = HudAnchor.BEFORE_MISC_OVERLAYS, space = HudRenderSpace.UNSCALED_LOGICAL)
public class ESP extends Module implements WorldRenderContributions.Contributor, HudRenderContributions.Contributor, PostProcessManager.Owner {
    private static final BooleanGroupValue.Member OPTION_PLAYERS = BooleanGroupValue.Member.of("players", true);
    private static final BooleanGroupValue.Member OPTION_FRIENDS = BooleanGroupValue.Member.of("friends", true);
    private static final BooleanGroupValue.Member OPTION_ENEMIES = BooleanGroupValue.Member.of("enemies", true);
    private static final BooleanGroupValue.Member OPTION_STAFF = BooleanGroupValue.Member.of("staff", true);
    private static final BooleanGroupValue.Member OPTION_ENTITIES = BooleanGroupValue.Member.of("entities", false);
    @Override
    public java.util.List<PostProcessPass> postProcessPasses() {
        return java.util.List.of(shaderEspPass);
    }


    private static final String MODE_FULL = "Full";
    private static final String MODE_CORNERS = "Corners";
    private static final String MODE_3D = "3D";
    private static final String MODE_SHADER = "Шейдер";
    private static final String SHADER_FILL_SOLID = "Solid";
    private static final String SHADER_FILL_SMOKE = "Smoke";
    private static final String COLOR_SOURCE_RELATIONS = "Relations";
    private static final String COLOR_SOURCE_CUSTOM = "Custom";
    private static final int OUTLINE_ALPHA = 145;
    private static final int COLOR_ALPHA = 210;
    private static final int HEALTH_ALPHA = 220;
    private static final int ABSORB_RGB = 0x3AA7FF;
    private static final float OUTLINE_EXPAND = 1.5f;
    private static final float OUTLINE_THICKNESS = 1.5f;
    private static final float COLOR_THICKNESS = 2.0f;
    private static final float GRAD_LIGHTEN = 0.30f;
    private static final float GRAD_DARKEN = 0.42f;
    private static final float HEALTH_BAR_WIDTH = 5.0f;
    private static final float HEALTH_BAR_GAP = 8.0f;
    private static final float HEALTH_BAR_INSET = 1.0f;
    private static final double AABB_TOP_OFFSET = 0.18;
    private static final float CORNER_SEGMENT_FRACTION = 0.27f;
    private static final boolean PIXEL_SNAP = true;
    private static final double SHADER_MAX_DISTANCE = 128.0;
    private static final float BOX_3D_GRADIENT_SPEED = 0.00115f;
    private static ProjectionMatrixBuffer shaderEspProjection;
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId("render_entities") private final BooleanValue renderEntities =
            new BooleanValue("espRenderEntities", false);
    @SettingId("entity_color") private final RGBColorValue entityColor =
            new RGBColorValue("espEntityColor", "#78C8FF").visibleWhen(renderEntities::get);
    @SettingId("search_entities") @SettingPicker(PickerMode.ENTITIES) private final ItemIdSetValue searchEntities =
            new ItemIdSetValue("espSearchEntities").visibleWhen(renderEntities::get);
    @SettingId("render_self") private final BooleanValue renderSelf =
            new BooleanValue("espRenderSelf", false);
    @CommonSetting("esp.box_mode") @SettingId("box_mode") private final ModeValue boxMode =
            new ModeValue("espBoxMode", MODE_FULL, MODE_FULL, MODE_CORNERS, MODE_3D, MODE_SHADER);
    @SettingId("frame_color_source") private final ModeValue frameColorSource =
            new ModeValue("espFrameColorSource", COLOR_SOURCE_RELATIONS, COLOR_SOURCE_RELATIONS, COLOR_SOURCE_CUSTOM).visibleWhen(() -> !is3DBox());
    @CommonSetting({"render.color_mode", "color_mode"}) @SettingId("frame_color_mode") private final EnumValue<AnimatedRenderColors.Mode> frameColorMode =
            new EnumValue<>("espFrameColorMode", AnimatedRenderColors.Mode.STATIC, AnimatedRenderColors.Mode.STATIC, AnimatedRenderColors.Mode.RAINBOW, AnimatedRenderColors.Mode.LIGHT_RAINBOW, AnimatedRenderColors.Mode.SKY, AnimatedRenderColors.Mode.FADE, AnimatedRenderColors.Mode.DOUBLE_COLOR, AnimatedRenderColors.Mode.ANALOGOUS, AnimatedRenderColors.Mode.THEME).visibleWhen(this::usesCustomFrameColors);
    @CommonSetting("render.primary_color") @SettingId("frame_primary_color") private final RGBColorValue framePrimaryColor =
            new RGBColorValue("espFramePrimaryColor", "#78C8FF").visibleWhen(this::usesPrimaryFrameColor);
    @CommonSetting("render.secondary_color") @SettingId("frame_secondary_color") private final RGBColorValue frameSecondaryColor =
            new RGBColorValue("espFrameSecondaryColor", "#B064FF").visibleWhen(this::usesSecondaryFrameColor);
    @CommonSetting({"render.color_speed", "color_speed"}) @SettingId("frame_color_speed") private final NumberValue<Integer> frameColorSpeed =
            new NumberValue<Integer>("espFrameColorSpeed", 18, 2, 54).visibleWhen(this::usesAnimatedFrameColors);
    @SettingId("frame_color_phase") private final NumberValue<Integer> frameColorPhase =
            new NumberValue<Integer>("espFrameColorPhase", 0, -360, 360).visibleWhen(this::usesAnimatedFrameColors);
    @SettingId("frame_color_spread") private final NumberValue<Integer> frameColorSpread =
            new NumberValue<Integer>("espFrameColorSpread", 180, -720, 720).visibleWhen(this::usesAnimatedFrameColors);
    @SettingId("frame_gradient_angle") private final NumberValue<Float> frameGradientAngle =
            new NumberValue<Float>("espFrameGradientAngle", 90.0f, -180.0f, 180.0f).visibleWhen(this::usesAnimatedFrameColors);
    @SettingId("frame_gradient_strength") private final NumberValue<Float> frameGradientStrength =
            new NumberValue<Float>("espFrameGradientStrength", 1.0f, 0.0f, 2.0f).visibleWhen(this::usesAnimatedFrameColors);
    @SettingId("shader_chams_entities") @SettingPicker(PickerMode.ENTITIES) private final SetValue shaderChamsEntities =
            new SetValue("espShaderChamsEntities", Set.of("minecraft:end_crystal")).visibleWhen(this::isShaderBox);
    @SettingId("shader_chams_entity_color") private final RGBColorValue shaderChamsEntityColor =
            new RGBColorValue("espShaderChamsEntityColor", "#B064FF").visibleWhen(this::isShaderBox);
    @CommonSetting("esp.health_bar") @SettingId("health_bar_left") private final BooleanValue healthBar =
            new BooleanValue("espHealthBar", true).visibleWhen(() -> !is3DBox() && !isShaderBox());
    @SettingId("health_bar_targets") private final BooleanGroupValue healthBarTargets =
            new BooleanGroupValue("espHealthBarTargets", List.of(OPTION_PLAYERS, OPTION_FRIENDS, OPTION_ENEMIES, OPTION_STAFF, OPTION_ENTITIES)).visibleWhen(() -> healthBar.get() && !is3DBox() && !isShaderBox());
    @CommonSetting("esp.health_bar_gradient") @SettingId("health_bar_gradient") private final BooleanValue healthBarGradient =
            new BooleanValue("espHealthBarGradient", true).visibleWhen(() -> healthBar.get() && !is3DBox() && !isShaderBox());
    @SettingId("health_bar_limit_distance") private final BooleanValue healthBarLimitDistance =
            new BooleanValue("espHealthBarLimitDistance", false).visibleWhen(() -> healthBar.get() && !is3DBox() && !isShaderBox());
    @CommonSetting({"esp.health_bar_distance", "health_bar_distance"}) @SettingId("health_bar_distance") private final NumberValue<Integer> healthBarDistance =
            new NumberValue<Integer>("espHealthBarDistance", 80, 5, 256).visibleWhen(() -> healthBar.get() && healthBarLimitDistance.get() && !is3DBox() && !isShaderBox());
    @CommonSetting({"esp.line_width", "line_width"}) @SettingId("line_width") private final NumberValue<Float> box3dLineWidth =
            new NumberValue<Float>("esp3dLineWidth", 1.5f, 0.5f, 6.0f).visibleWhen(this::is3DBox);
    @SettingId("gradient_strength") private final NumberValue<Float> box3dGradientStrength =
            new NumberValue<Float>("esp3dGradientStrength", 1.35f, 0.0f, 2.5f).visibleWhen(this::is3DBox);
    @SettingId("fill_alpha") private final NumberValue<Float> box3dFillAlpha =
            new NumberValue<Float>("esp3dFillAlpha", 0.30f, 0.0f, 1.0f).visibleWhen(this::is3DBox);
    @SettingId("outline_alpha") private final NumberValue<Float> box3dOutlineAlpha =
            new NumberValue<Float>("esp3dOutlineAlpha", 1.0f, 0.0f, 1.0f).visibleWhen(this::is3DBox);
    @SettingId("glow_animation") private final EnumValue<GlowSurfaces.Animation> box3dAnimation =
            new EnumValue<>("esp3dGlowAnimation", GlowSurfaces.Animation.BREATHE, GlowSurfaces.Animation.values()).visibleWhen(this::is3DBox);
    @SettingId("glow_speed") private final NumberValue<Float> box3dAnimationSpeed =
            new NumberValue<Float>("esp3dGlowSpeed", 1.0f, 0.1f, 5.0f).visibleWhen(() -> is3DBox() && box3dAnimation.get() != GlowSurfaces.Animation.STATIC);
    @SettingId("glow_accent") private final NumberValue<Float> box3dAccent =
            new NumberValue<Float>("esp3dGlowAccent", 0.75f, 0.0f, 1.0f).visibleWhen(this::is3DBox);
    @SettingId("face_glow") private final NumberValue<Float> box3dFaceGlow =
            new NumberValue<Float>("esp3dFaceGlow", 0.75f, 0.0f, 2.0f).visibleWhen(this::is3DBox);
    @SettingId("line_glow") private final NumberValue<Float> box3dLineGlow =
            new NumberValue<Float>("esp3dLineGlow", 1.35f, 0.0f, 4.0f).visibleWhen(this::is3DBox);
    @SettingId("shader_glow_enabled") private final BooleanValue shaderGlow =
            new BooleanValue("espShaderGlowEnabled", true).visibleWhen(this::isShaderBox);
    @SettingId("shader_glow_strength") private final NumberValue<Float> shaderGlowStrength =
            new NumberValue<Float>("espShaderGlowStrength", 8.0f, 1.0f, 48.0f).visibleWhen(() -> isShaderBox() && shaderGlow.get());
    @SettingId("shader_glow_alpha") private final NumberValue<Float> shaderGlowAlpha =
            new NumberValue<Float>("espShaderGlowAlpha", 0.72f, 0.0f, 1.0f).visibleWhen(() -> isShaderBox() && shaderGlow.get());
    @SettingId("shader_glow_intensity") private final NumberValue<Float> shaderGlowIntensity =
            new NumberValue<Float>("espShaderGlowIntensity", 1.25f, 0.10f, 4.0f).visibleWhen(() -> isShaderBox() && shaderGlow.get());
    @SettingId("shader_outline_enabled") private final BooleanValue shaderOutline =
            new BooleanValue("espShaderOutlineEnabled", true).visibleWhen(this::isShaderBox);
    @SettingId("shader_outline_width") private final NumberValue<Float> shaderOutlineWidth =
            new NumberValue<Float>("espShaderOutlineWidth", 2.0f, 0.5f, 18.0f).visibleWhen(() -> isShaderBox() && shaderOutline.get());
    @SettingId("shader_outline_alpha") private final NumberValue<Float> shaderOutlineAlpha =
            new NumberValue<Float>("espShaderOutlineAlpha", 0.92f, 0.0f, 1.0f).visibleWhen(() -> isShaderBox() && shaderOutline.get());
    @SettingId("shader_outline_intensity") private final NumberValue<Float> shaderOutlineIntensity =
            new NumberValue<Float>("espShaderOutlineIntensity", 1.15f, 0.10f, 4.0f).visibleWhen(() -> isShaderBox() && shaderOutline.get());
    @SettingId("shader_fill_enabled") private final BooleanValue shaderFill =
            new BooleanValue("espShaderFillEnabled", true).visibleWhen(this::isShaderBox);
    @SettingId("shader_fill_style") private final ModeValue shaderFillStyle =
            new ModeValue("espShaderFillStyle", SHADER_FILL_SOLID, SHADER_FILL_SOLID, SHADER_FILL_SMOKE).visibleWhen(() -> isShaderBox() && shaderFill.get());
    @SettingId("shader_smoke_scale") private final NumberValue<Float> shaderSmokeScale =
            new NumberValue<Float>("espShaderSmokeScale", 2.60f, 0.35f, 8.0f).visibleWhen(() -> isShaderBox() && shaderFill.get() && isShaderSmokeFill());
    @SettingId("shader_smoke_speed") private final NumberValue<Float> shaderSmokeSpeed =
            new NumberValue<Float>("espShaderSmokeSpeed", 0.55f, 0.0f, 3.0f).visibleWhen(() -> isShaderBox() && shaderFill.get() && isShaderSmokeFill());
    @SettingId("shader_smoke_octaves") private final NumberValue<Integer> shaderSmokeOctaves =
            new NumberValue<Integer>("espShaderSmokeOctaves", 4, 1, 6).visibleWhen(() -> isShaderBox() && shaderFill.get() && isShaderSmokeFill());
    @SettingId("shader_smoke_contrast") private final NumberValue<Float> shaderSmokeContrast =
            new NumberValue<Float>("espShaderSmokeContrast", 1.20f, 0.35f, 3.0f).visibleWhen(() -> isShaderBox() && shaderFill.get() && isShaderSmokeFill());
    @SettingId("shader_fill_alpha") private final NumberValue<Float> shaderFillAlpha =
            new NumberValue<Float>("espShaderFillAlpha", 0.41f, 0.0f, 1.0f).visibleWhen(() -> isShaderBox() && shaderFill.get());
    @SettingId("shader_dark_multiplier") private final NumberValue<Float> shaderDarkMultiplier =
            new NumberValue<Float>("espShaderDarkMultiplier", 0.55f, 0.0f, 1.5f).visibleWhen(this::isShaderBox);
    private final PostProcessPass shaderEspPass = new ShaderEspPass();
    private final SubmitNodeStorage shaderEspCommandQueue = new SubmitNodeStorage();
    private TextureTarget shaderMask;
    private final MaskBlurScratch shaderGlowScratch = new MaskBlurScratch();
    private final MaskBlurScratch shaderOutlineScratch = new MaskBlurScratch();
    private final SeparableMaskBlurComputeBackend shaderEspComputeBlur = new SeparableMaskBlurComputeBackend();
    private FeatureRenderDispatcher shaderEspRenderDispatcher;
    private RenderBuffers shaderEspRenderBuffers;
    private int shaderBufferW = -1;
    private int shaderBufferH = -1;

    /**
     * Lower-cased, trimmed copy of the user's entity-id list. A configured entry matches either the full
     * "namespace:path" id or just the path (which also covers the bare "zombie" spelling for vanilla ids).
     */
    private static Set<String> normalizeEntityIds(Set<String> selected) {
        Set<String> normalized = new java.util.HashSet<>(Math.max(4, selected.size() * 2));
        for (String raw : selected) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            normalized.add(raw.trim().toLowerCase(Locale.ROOT));
        }
        return normalized;
    }

    /** Registry id string of an entity type, memoised: the registry is frozen, and toString() allocates. */
    private static String entityTypeKey(net.minecraft.world.entity.EntityType<?> type) {
        String cached = ENTITY_TYPE_KEYS.get(type);
        if (cached != null) {
            return cached;
        }
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        String key = id != null ? id.toString() : "";
        ENTITY_TYPE_KEYS.put(type, key);
        return key;
    }

    private static final java.util.Map<net.minecraft.world.entity.EntityType<?>, String> ENTITY_TYPE_KEYS =
            new java.util.IdentityHashMap<>();

    private static GpuSampler getShaderEspSampler() {
        return PostProcessManager.getSampler();
    }

    private static String formatHealth(float health) {
        if (Math.abs(health - Math.round(health)) < 0.05f) {
            return Math.round(health) + " HP";
        }
        return FastFormat.oneDecimal(health) + " HP";
    }

    private static int boxGradientColor(int baseRgb, AABB box, double x, double y, double z,
                                        int alpha, float strength, float entityPhase) {
        double nx = safeRatio(x - box.minX, box.maxX - box.minX);
        double ny = safeRatio(y - box.minY, box.maxY - box.minY);
        double nz = safeRatio(z - box.minZ, box.maxZ - box.minZ);
        // The color animation follows the entity, not its moving world-space AABB.
        double phase = FastFps.frameTiming().phase(BOX_3D_GRADIENT_SPEED, VisualSource.FRAME) + entityPhase * (Math.PI * 2.0);
        double waveA = 0.5 + 0.5 * Math.sin(phase + nx * 2.65 + ny * 5.30 - nz * 1.75);
        double waveB = 0.5 + 0.5 * Math.sin(phase * 0.72 - nx * 3.10 + ny * 1.35 + nz * 4.40);
        float t = clamp01((float) (ny * 0.44 + nz * 0.18 + (1.0 - nx) * 0.16 + waveA * 0.16 + waveB * 0.12));

        int darkRgb = mixRgb(baseRgb, 0x000000, clamp01(0.18f + 0.36f * strength));
        int lightRgb = mixRgb(baseRgb, 0xFFFFFF, clamp01(0.16f + 0.40f * strength));
        int gradientRgb = mixRgb(darkRgb, lightRgb, t);
        int preservedRgb = mixRgb(baseRgb, gradientRgb, clamp01(strength));
        return withAlpha(preservedRgb, alpha);
    }

    private static double safeRatio(double value, double length) {
        if (length <= 0.0001) return 0.0;
        if (value <= 0.0) return 0.0;
        if (value >= length) return 1.0;
        return value / length;
    }

    private boolean usesCustomFrameColors() {
        return !is3DBox() && COLOR_SOURCE_CUSTOM.equalsIgnoreCase(frameColorSource.get());
    }

    private boolean usesAnimatedFrameColors() {
        return usesCustomFrameColors() && AnimatedRenderColors.animated(frameColorMode.get());
    }

    private boolean usesPrimaryFrameColor() {
        if (!usesCustomFrameColors()) return false;
        return switch (frameColorMode.get()) {
            case STATIC, FADE, DOUBLE_COLOR, ANALOGOUS -> true;
            case RAINBOW, LIGHT_RAINBOW, SKY, THEME -> false;
        };
    }

    private boolean usesSecondaryFrameColor() {
        return usesCustomFrameColors() && AnimatedRenderColors.usesSecondary(frameColorMode.get());
    }

    private static float shaderSmokeTime() {
        return (System.currentTimeMillis() % 600_000L) / 1000.0f;
    }

    private int customPaletteColor(double tx, double ty, int alpha) {
        float progress = gradientProgress(tx, ty, frameGradientAngle.get());
        float spread = frameColorSpread.get() * frameGradientStrength.get();
        int phase = frameColorPhase.get() + Math.round(progress * spread);
        int primary = withAlpha(framePrimaryColor.getArgb(), alpha);
        int secondary = withAlpha(frameSecondaryColor.getArgb(), alpha);
        return AnimatedRenderColors.withAlpha(AnimatedRenderColors.resolve(
                frameColorMode.get(),
                frameColorSpeed.get(),
                phase,
                primary,
                secondary,
                true
        ), alpha);
    }

    private int shaderPalettePrimary() {
        int primary = withAlpha(framePrimaryColor.getArgb(), 255);
        return AnimatedRenderColors.angularPrimaryColor(frameColorMode.get(), primary);
    }

    private int shaderPaletteSecondary() {
        int primary = withAlpha(framePrimaryColor.getArgb(), 255);
        int secondary = withAlpha(frameSecondaryColor.getArgb(), 255);
        return AnimatedRenderColors.angularSecondaryColor(frameColorMode.get(), primary, secondary);
    }

    private float shaderPaletteBaseAngle() {
        if (!usesAnimatedFrameColors()) return frameColorPhase.get();
        int speed = Math.max(1, frameColorSpeed.get());
        long timeAngle = (System.currentTimeMillis() / speed) % 360L;
        return (float) timeAngle + frameColorPhase.get();
    }

    private float shaderPaletteSpread() {
        return frameColorSpread.get() * frameGradientStrength.get();
    }

    private static float gradientProgress(double tx, double ty, float angleDeg) {
        double x = Math.max(0.0, Math.min(1.0, tx));
        double y = Math.max(0.0, Math.min(1.0, ty));
        double radians = Math.toRadians(angleDeg);
        double dx = Math.cos(radians);
        double dy = Math.sin(radians);
        double projection = x * dx + y * dy;
        double min = Math.min(0.0, dx) + Math.min(0.0, dy);
        double max = Math.max(0.0, dx) + Math.max(0.0, dy);
        double range = max - min;
        if (range <= 1.0e-6) return 0.5f;
        return clamp01((float) ((projection - min) / range));
    }

    private static int withAlpha(int rgb, int alpha) {
        int a = clamp(alpha);
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    private static int alpha255(float alpha) {
        return clamp(Math.round(clamp01(alpha) * 255.0f));
    }

    private static int mixRgb(int rgbA, int rgbB, float t) {
        float clamped = Math.max(0f, Math.min(1f, t));
        int ar = (rgbA >>> 16) & 0xFF;
        int ag = (rgbA >>> 8) & 0xFF;
        int ab = rgbA & 0xFF;
        int br = (rgbB >>> 16) & 0xFF;
        int bg = (rgbB >>> 8) & 0xFF;
        int bb = rgbB & 0xFF;

        int r = Math.round(ar + (br - ar) * clamped);
        int g = Math.round(ag + (bg - ag) * clamped);
        int b = Math.round(ab + (bb - ab) * clamped);
        return (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    private static int scaleRgb(int rgb, float multiplier) {
        float m = Math.max(0.0f, Math.min(2.0f, multiplier));
        int r = Math.round(((rgb >>> 16) & 0xFF) * m);
        int g = Math.round(((rgb >>> 8) & 0xFF) * m);
        int b = Math.round((rgb & 0xFF) * m);
        return (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    private static float clamp01(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }

    private static int healthRgb(float ratio) {
        float t = clamp01(ratio);
        if (t >= 0.5f) {
            float k = (t - 0.5f) / 0.5f;
            return mixRgb(0xFFFF00, 0x00FF00, k);
        }
        float k = t / 0.5f;
        return mixRgb(0xFF0000, 0xFFFF00, k);
    }

    private static int clamp(int v) {
        if (v < 0) return 0;
        if (v > 255) return 255;
        return v;
    }

    private static int mixArgb(int a, int b, float t) {
        float clamped = clamp01(t);
        int aa = (a >>> 24) & 0xFF;
        int ar = (a >>> 16) & 0xFF;
        int ag = (a >>> 8) & 0xFF;
        int ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF;
        int br = (b >>> 16) & 0xFF;
        int bg = (b >>> 8) & 0xFF;
        int bb = b & 0xFF;

        int oa = Math.round(aa + (ba - aa) * clamped);
        int or = Math.round(ar + (br - ar) * clamped);
        int og = Math.round(ag + (bg - ag) * clamped);
        int ob = Math.round(ab + (bb - ab) * clamped);
        return (clamp(oa) << 24) | (clamp(or) << 16) | (clamp(og) << 8) | clamp(ob);
    }

    @Override
    public void renderHud(UiDrawContext renderer, TextRenderer textRenderer, GuiGraphicsExtractor ctx, float tickDelta) {
        if (!isEnabled() || mc.level == null || mc.player == null) return;

        Vec3 camPos = mc.gameRenderer.mainCamera().position();

        if (!is3DBox() && !isShaderBox()) {
            List<RenderEntry> playerEntries = collectPlayerEntries(camPos);
            playerEntries.sort(Comparator.comparingDouble(RenderEntry::distSq).reversed());

            for (RenderEntry entry : playerEntries) {
                draw2DESP(renderer, entry.entity(), tickDelta, entry.color(), entry.distSq());
            }
        }

        renderSearchEntityOverlay(renderer, textRenderer, tickDelta, camPos);
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || !is3DBox() || mc.level == null || mc.player == null) return;

        Vec3 camPos = mc.gameRenderer.mainCamera().position();
        List<RenderEntry> entries = collectPlayerEntries(camPos);
        if (renderEntities.get()) entries.addAll(collectSearchEntityEntries(camPos));
        if (entries.isEmpty()) return;
        GlowSurfaces.Batch glow = GlowSurfaces.begin(renderer, false,
                box3dAnimation.get(), box3dAnimationSpeed.get(), box3dAccent.get());
        if (glow == null) return;
        entries.sort(Comparator.comparingDouble(RenderEntry::distSq).reversed());
        for (RenderEntry entry : entries) {
            Entity entity = entry.entity();
            AABB box = resolveWorldBox(entity, tickDelta, shouldUseHitboxExpansion(entity));
            add3DGlowBox(glow, box, resolve3DColor(entity, entry.color()), stable3DPhase(entity));
        }
    }

    @Override
    public void onDisable() {
        shaderEspComputeBlur.close();
        destroyShaderBuffers();
        closeShaderEspProjection();
        closeShaderEspRenderDispatcher();
    }

    private static void closeShaderEspProjection() {
        if (shaderEspProjection != null) {
            shaderEspProjection.close();
            shaderEspProjection = null;
        }
    }

    private void closeShaderEspRenderDispatcher() {
        if (shaderEspRenderDispatcher != null) {
            shaderEspRenderDispatcher.close();
            shaderEspRenderDispatcher = null;
        }
        if (shaderEspRenderBuffers != null) {
            shaderEspRenderBuffers.close();
            shaderEspRenderBuffers = null;
        }
    }

    private List<RenderEntry> collectPlayerEntries(Vec3 camPos) {
        List<RenderEntry> entries = new ArrayList<>();

        for (Player player : mc.level.players()) {
            if (!shouldRenderPlayer(player)) continue;
            int color = resolvePlayerColor(player);
            double distSq = player.distanceToSqr(camPos);
            entries.add(new RenderEntry(player, color, distSq));
        }

        return entries;
    }

    private List<RenderEntry> collectSearchEntityEntries(Vec3 camPos) {
        List<RenderEntry> entries = new ArrayList<>();
        if (!renderEntities.get()) return entries;

        // Matching entities only change on spawn/despawn or when the id list is edited, so scan once per tick.
        Set<String> selected = searchEntities.get();
        long tick = mc.level.getGameTime();
        int selectionHash = selected.hashCode();
        if (searchMatchLevel != mc.level || searchMatchTick != tick || searchMatchSelectionHash != selectionHash) {
            searchMatchLevel = mc.level;
            searchMatchTick = tick;
            searchMatchSelectionHash = selectionHash;
            searchMatches.clear();
            searchMatchNames.clear();
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (!shouldRenderEntity(entity)) continue;
                searchMatches.add(entity);
                searchMatchNames.add(entity.getDisplayName() != null
                        ? entity.getDisplayName().getString()
                        : entity.getName().getString());
            }
        }
        if (searchMatches.isEmpty()) return entries;

        int color = entityColor.getArgb();
        for (int i = 0, size = searchMatches.size(); i < size; i++) {
            Entity entity = searchMatches.get(i);
            if (entity.isRemoved()) continue;
            entries.add(new RenderEntry(entity, color, entity.distanceToSqr(camPos), searchMatchNames.get(i)));
        }

        return entries;
    }

    private boolean shouldRenderPlayer(Player p) {
        if (p == null) return false;
        if (p == mc.player) {
            if (mc.options.getCameraType().isFirstPerson()) return false;
            return renderSelf.get();
        }
        return true;
    }

    private boolean shouldRenderEntity(Entity e) {
        if (e == null) return false;
        if (e instanceof Player) return false;
        if (e == mc.player) return false;
        String key = entityTypeKey(e.getType());
        if (key.isEmpty()) return false;
        return searchEntities.get().contains(key);
    }

    private int resolvePlayerColor(Player p) {
        return CategoryService.getColor(p);
    }

    private int resolve3DColor(Entity entity, int fallbackColor) {
        if (entity instanceof Player player) {
            return CategoryService.getColor(player);
        }
        return fallbackColor;
    }

    private boolean renderShaderEsp(GpuTextureView src, GpuTextureView dst, float tickDelta) {
        if (!isEnabled() || !isShaderBox() || mc.level == null || mc.player == null) {
            return false;
        }
        if (!shaderGlow.get() && !shaderOutline.get() && !shaderFill.get()) {
            return false;
        }

        Vec3 camPos = mc.gameRenderer.mainCamera().position();
        List<RenderEntry> entries = collectShaderEntries(camPos);
        if (entries.isEmpty()) {
            return false;
        }

        if (dst == null || dst.getWidth(0) <= 0 || dst.getHeight(0) <= 0) return false;
        int width = dst.getWidth(0);
        int height = dst.getHeight(0);
        ensureShaderBuffers(width, height);
        if (shaderMask == null) {
            return false;
        }

        if (!renderShaderEntityMask(entries, tickDelta)) {
            return false;
        }

        PostProcessManager.copy(src, dst);

        return renderShaderColorPass(dst, width, height);
    }

    private List<RenderEntry> collectShaderEntries(Vec3 camPos) {
        List<RenderEntry> entries = new ArrayList<>();
        double maxDistSq = SHADER_MAX_DISTANCE * SHADER_MAX_DISTANCE;

        for (RenderEntry entry : collectPlayerEntries(camPos)) {
            if (entry.distSq() > maxDistSq) {
                continue;
            }
            entries.add(entry);
        }

        for (RenderEntry entry : collectShaderChamsEntityEntries(camPos, maxDistSq)) {
            entries.add(entry);
        }

        entries.sort(Comparator.comparingDouble(RenderEntry::distSq).reversed());
        return entries;
    }

    private List<RenderEntry> collectShaderChamsEntityEntries(Vec3 camPos, double maxDistSq) {
        List<RenderEntry> entries = new ArrayList<>();
        Set<String> selected = shaderChamsEntities.get();
        if (selected == null || selected.isEmpty()) {
            return entries;
        }

        // Which entities match the configured ids only changes when entities spawn/despawn or the list is
        // edited, so the scan over every rendered entity runs once per game tick; frames only measure the
        // distance of the (few) matches.
        long tick = mc.level.getGameTime();
        int selectionHash = selected.hashCode();
        if (chamsMatchLevel != mc.level || chamsMatchTick != tick || chamsMatchSelectionHash != selectionHash) {
            chamsMatchLevel = mc.level;
            chamsMatchTick = tick;
            chamsMatchSelectionHash = selectionHash;
            chamsMatches.clear();
            Set<String> normalized = normalizeEntityIds(selected);
            if (!normalized.isEmpty()) {
                java.util.Map<net.minecraft.world.entity.EntityType<?>, Boolean> typeMatches = new java.util.IdentityHashMap<>();
                for (Entity entity : mc.level.entitiesForRendering()) {
                    if (shouldRenderShaderChamsEntity(entity, normalized, typeMatches)) {
                        chamsMatches.add(entity);
                    }
                }
            }
        }
        if (chamsMatches.isEmpty()) {
            return entries;
        }

        int color = shaderChamsEntityColor.getArgb();
        for (int i = 0, size = chamsMatches.size(); i < size; i++) {
            Entity entity = chamsMatches.get(i);
            if (entity.isRemoved()) {
                continue;
            }
            double distSq = entity.distanceToSqr(camPos);
            if (distSq > maxDistSq) {
                continue;
            }
            entries.add(new RenderEntry(entity, color, distSq));
        }
        return entries;
    }

    private boolean shouldRenderShaderChamsEntity(Entity entity,
                                                  Set<String> normalized,
                                                  java.util.Map<net.minecraft.world.entity.EntityType<?>, Boolean> typeMatches) {
        if (entity == null) return false;
        if (entity instanceof Player) return false;
        if (entity == mc.player) return false;

        net.minecraft.world.entity.EntityType<?> type = entity.getType();
        Boolean matches = typeMatches.get(type);
        if (matches == null) {
            String full = entityTypeKey(type);
            boolean hit = false;
            if (!full.isEmpty()) {
                int colon = full.indexOf(':');
                String path = colon >= 0 ? full.substring(colon + 1) : full;
                hit = normalized.contains(full) || normalized.contains(path);
            }
            matches = hit;
            typeMatches.put(type, matches);
        }
        return matches;
    }

    private net.minecraft.client.multiplayer.ClientLevel chamsMatchLevel;
    private long chamsMatchTick = Long.MIN_VALUE;
    private int chamsMatchSelectionHash;
    private final List<Entity> chamsMatches = new ArrayList<>();
    private final List<Entity> searchMatches = new ArrayList<>();
    private final List<String> searchMatchNames = new ArrayList<>();
    private net.minecraft.client.multiplayer.ClientLevel searchMatchLevel;
    private long searchMatchTick = Long.MIN_VALUE;
    private int searchMatchSelectionHash;

    private boolean renderShaderColorPass(GpuTextureView dst, int width, int height) {
        if (shaderMask.getColorTextureView() == null) {
            return false;
        }

        float darkMultiplier = shaderDarkMultiplier.get();
        boolean rendered = false;

        if (shaderGlow.get()) {
            float glowRadius = Math.max(1.0f, shaderGlowStrength.get());
            GpuTextureView glowMask = blurShaderMask(shaderMask, glowRadius, width, height, false);
            drawShaderGradient(glowMask, dst, width, height,
                    alpha255(shaderGlowAlpha.get()),
                    darkMultiplier,
                    shaderGlowIntensity.get(), true);
            rendered = true;
        }

        if (shaderFill.get()) {
            if (isShaderSmokeFill()) {
                drawShaderSmoke(shaderMask, dst, width, height);
            } else {
                drawShaderGradient(shaderMask.getColorTextureView(), dst, width, height,
                        alpha255(shaderFillAlpha.get()),
                        darkMultiplier,
                        1.0f, false);
            }
            rendered = true;
        }

        if (shaderOutline.get()) {
            float outlineRadius = Math.max(0.5f, shaderOutlineWidth.get());
            GpuTextureView outlineMask = blurShaderMask(shaderMask, outlineRadius, width, height, true);
            drawShaderGradient(outlineMask, dst, width, height,
                    alpha255(shaderOutlineAlpha.get()),
                    darkMultiplier,
                    shaderOutlineIntensity.get(), true);
            rendered = true;
        }

        return rendered;
    }

    private GpuTextureView blurShaderMask(RenderTarget input, float radius, int width, int height, boolean outline) {
        GpuTextureView inputView = input != null ? input.getColorTextureView() : null;
        if (inputView == null) return null;

        MaskBlurPlan plan = MaskBlurPlan.create(width, height, radius, outline);
        GpuTextureView compute = shaderEspComputeBlur.blur(
                CombatantRenderSystem.rhi(), inputView, getShaderEspSampler(), plan);
        if (compute != null) return compute;

        MaskBlurScratch scratch = outline ? shaderOutlineScratch : shaderGlowScratch;
        scratch.ensure(plan.width(), plan.height());
        GpuTextureView current = inputView;
        for (int i = 0; i < plan.passes().size(); i++) {
            TextureTarget output = scratch.targets[i & 1];
            ShaderEspBlurUniforms.update(plan, plan.passes().get(i));
            FullScreenRenderer.begin("Combatant Mask Blur " + plan.passes().get(i).stage().name())
                    .attachment(output.getColorTextureView())
                    .pipeline(output.getColorTexture().getFormat() == GpuFormat.RGBA16_FLOAT
                            ? ShaderEspPipelines.SHADER_ESP_SHADOW_FP16 : ShaderEspPipelines.SHADER_ESP_SHADOW)
                    .uniform("ShaderEspBlur", ShaderEspBlurUniforms.get())
                    .sampler("u_Texture", current, getShaderEspSampler())
                    .end();
            current = output.getColorTextureView();
        }
        return current;
    }

    private void drawShaderGradient(GpuTextureView input, GpuTextureView dst, int width, int height, int alpha,
                                    float darkMultiplier, float intensity, boolean exteriorEffect) {
        if (input == null || dst == null) return;
        boolean overrideColor = usesCustomFrameColors();
        ShaderEspGradientUniforms.update(
                0.0f,
                0.0f,
                width,
                height,
                shaderPalettePrimary(),
                shaderPaletteSecondary(),
                AnimatedRenderColors.shaderMode(frameColorMode.get()),
                shaderPaletteBaseAngle(),
                shaderPaletteSpread(),
                frameGradientAngle.get(),
                darkMultiplier,
                overrideColor ? 1.0f : 0.0f,
                Math.max(0.0f, Math.min(4.0f, intensity)),
                alpha / 255.0f,
                exteriorEffect
        );
        FullScreenRenderer.begin("Combatant Fullscreen Pass")
                .attachment(dst)
                .pipeline(dst.texture().getFormat() == GpuFormat.RGBA16_FLOAT
                        ? ShaderEspPipelines.SHADER_ESP_GRADIENT_HDR : ShaderEspPipelines.SHADER_ESP_GRADIENT)
                .uniform("ShaderEspGradient", ShaderEspGradientUniforms.get())
                .sampler("u_Texture", input, getShaderEspSampler())
                .sampler("u_Mask", shaderMask.getColorTextureView(), getShaderEspSampler())
                .end();
    }

    private void drawShaderSmoke(RenderTarget input, GpuTextureView dst, int width, int height) {
        boolean overrideColor = usesCustomFrameColors();
        ShaderEspSmokeUniforms.update(
                0.0f,
                0.0f,
                width,
                height,
                shaderSmokeTime(),
                shaderSmokeScale.get(),
                shaderSmokeSpeed.get(),
                clamp01(shaderFillAlpha.get()),
                shaderSmokeOctaves.get(),
                shaderSmokeContrast.get(),
                overrideColor ? 1.0f : 0.0f,
                1.0f,
                shaderPalettePrimary(),
                shaderPaletteSecondary(),
                AnimatedRenderColors.shaderMode(frameColorMode.get()),
                shaderPaletteBaseAngle(),
                shaderPaletteSpread(),
                frameGradientAngle.get()
        );
        FullScreenRenderer.begin("Combatant Fullscreen Pass")
                .attachment(dst)
                .pipeline(dst.texture().getFormat() == GpuFormat.RGBA16_FLOAT
                        ? ShaderEspPipelines.SHADER_ESP_SMOKE_HDR : ShaderEspPipelines.SHADER_ESP_SMOKE)
                .uniform("ShaderEspSmoke", ShaderEspSmokeUniforms.get())
                .sampler("u_Texture", input.getColorTextureView(), getShaderEspSampler())
                .end();
    }

    private void ensureShaderBuffers(int width, int height) {
        if (shaderMask == null) {
            shaderMask = new TextureTarget("combatant-shader-esp-mask", width, height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        } else if (width != shaderBufferW || height != shaderBufferH) {
            shaderMask.resize(width, height);
            shaderGlowScratch.close();
            shaderOutlineScratch.close();
        }
        shaderBufferW = width;
        shaderBufferH = height;
    }

    private void destroyShaderBuffers() {
        if (shaderMask != null) shaderMask.destroyBuffers();
        shaderGlowScratch.close();
        shaderOutlineScratch.close();
        shaderMask = null;
        shaderBufferW = 0;
        shaderBufferH = 0;
    }

    private static final class MaskBlurScratch {
        private final TextureTarget[] targets = new TextureTarget[2];
        private int width;
        private int height;

        private void ensure(int w, int h) {
            if (targets[0] != null && targets[1] != null && width == w && height == h) return;
            close();
            try {
                for (int i = 0; i < targets.length; i++) {
                    String name = "combatant-shader-esp-blur-" + i;
                    try {
                        targets[i] = new TextureTarget(name, w, h, GpuFormat.RGBA16_FLOAT, null);
                    } catch (RuntimeException ex) {
                        targets[i] = new TextureTarget(name, w, h, GpuFormat.RGBA8_UNORM, null);
                    }
                }
                width = w;
                height = h;
            } catch (RuntimeException ex) {
                close();
                throw ex;
            }
        }

        private void close() {
            for (int i = 0; i < targets.length; i++) {
                if (targets[i] != null) targets[i].destroyBuffers();
                targets[i] = null;
            }
            width = 0;
            height = 0;
        }
    }

    private boolean renderShaderEntityMask(List<RenderEntry> entries, float tickDelta) {
        if (entries.isEmpty() || shaderMask == null) {
            return false;
        }

        LevelRenderer worldRenderer = mc.levelRenderer;
        if (worldRenderer == null) {
            return false;
        }

        // Shader ESP already softens/dilates the silhouette in post. Rendering the auxiliary
        // Masking the entity pass multiplies its cost without changing its result.
        // producing a meaningful final-quality gain, so keep this mask single-sampled.
        RenderTarget target = shaderMask;

        var colorTex = target.getColorTexture();
        if (colorTex == null) {
            return false;
        }

        var encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.clearColorTexture(colorTex, new org.joml.Vector4f(0.0f, 0.0f, 0.0f, 0.0f));

        var depthTex = target.getDepthTexture();
        if (depthTex != null) {
            encoder.clearDepthTexture(depthTex, 1.0);
        }

        GpuBufferSlice prevProjection = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType prevProjectionType = RenderSystem.getProjectionType();
        Matrix4f prevMeshProjection = MeshRenderer.projection();
        Matrix4f prevWorldProjection = new Matrix4f(RenderState.worldProjection);
        boolean prevRendering3D = RenderState.rendering3D;

        if (shaderEspProjection == null) {
            shaderEspProjection = new ProjectionMatrixBuffer("combatant-shader-esp-projection");
        }
        Matrix4f espProjection = CombatantWorldMatrices.renderProjectionMatrix();
        if (espProjection == null) {
            espProjection = new Matrix4f(RenderState.worldProjection);
        }
        RenderSystem.setProjectionMatrix(shaderEspProjection.getBuffer(espProjection), ProjectionType.PERSPECTIVE);
        MeshRenderer.setProjection(espProjection);
        RenderState.worldProjection.set(espProjection);
        RenderState.rendering3D = true;

        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.identity();
        Matrix4f capturedPosition = CombatantWorldMatrices.positionMatrix();
        Matrix4f captureView = capturedPosition != null ? new Matrix4f(capturedPosition) : new Matrix4f();
        if (capturedPosition == null && mc.gameRenderer != null && mc.gameRenderer.mainCamera() != null) {
            captureView.rotation(mc.gameRenderer.mainCamera().rotation().conjugate(new Quaternionf()));
        }
        modelView.mul(captureView);

        PoseStack matrices = new PoseStack();
        try (ShaderEspRenderContext.Scope ignored = ShaderEspRenderContext.enter()) {
            LevelRendererAccessor accessor = (LevelRendererAccessor) worldRenderer;
            LevelRenderState base = accessor.combatant$getWorldRenderState();
            if (base == null || base.cameraRenderState == null) {
                return false;
            }

            LevelRenderState temp = new LevelRenderState();
            temp.cameraRenderState = base.cameraRenderState;
            temp.shouldShowEntityOutlines = true;

            shaderEspCommandQueue.getSubmitsPerOrder().clear();

            EntityRenderDispatcher entityRenderManager = mc.getEntityRenderDispatcher();
            for (RenderEntry entry : entries) {
                Entity entity = entry.entity();
                EntityRenderer<?, ?> entityRenderer =
                        ((EntityRenderManagerAccessor) entityRenderManager).combatant$invokeGetRenderer(entity);
                if (entityRenderer == null) {
                    continue;
                }

                EntityRenderState state = ((EntityRendererAccessor) entityRenderer).combatant$invokeCreateRenderState();
                ((EntityRendererAccessor) entityRenderer).combatant$invokeUpdateRenderState(entity, state, tickDelta);
                if (state == null) {
                    continue;
                }

                state.outlineColor = 0xFF000000 | (entry.color() & 0x00FFFFFF);
                state.shadowRadius = 0.0f;
                state.shadowPieces.clear();
                state.nameTag = null;
                state.nameTagAttachment = null;
                temp.entityRenderStates.add(state);
            }

            if (temp.entityRenderStates.isEmpty()) {
                return false;
            }

            FeatureRenderDispatcher dispatcher = getShaderEspRenderDispatcher();
            if (dispatcher == null) {
                return false;
            }

            boolean standaloneDispatcher = dispatcher == shaderEspRenderDispatcher && shaderEspRenderBuffers != null;
            PlayerModelGpuRenderer.beginShaderEspMaskCapture(target);
            try {
                try (var bypass = combatant.client.render.visibility.WorldVisibilityService.get().bypassRendering()) {
                    accessor.combatant$invokeSubmitEntities(matrices, temp, shaderEspCommandQueue);
                }
                boolean vanillaMask;
                try {
                    vanillaMask = combatant.client.render.engine.renderer.FeatureTargetRenderer.render(
                            "combatant:shader-esp-mask", dispatcher, shaderEspCommandQueue,
                            target.getColorTextureView(), target.getDepthTextureView(),
                            combatant.client.render.engine.renderer.FeatureTargetRenderer.Selection.OUTLINE);
                } finally {
                    if (standaloneDispatcher) {
                        shaderEspRenderBuffers.endFrame();
                    }
                }
                boolean playerModelMask = PlayerModelGpuRenderer.finishShaderEspMaskCapture(
                        target, captureView, espProjection);
                if (!vanillaMask && !playerModelMask) return false;
            } finally {
                PlayerModelGpuRenderer.abortShaderEspMaskCapture();
            }
        } finally {
            modelView.popMatrix();
            MeshRenderer.setProjection(prevMeshProjection);
            RenderState.worldProjection.set(prevWorldProjection);
            RenderState.rendering3D = prevRendering3D;
            if (prevProjection != null && prevProjectionType != null) {
                RenderSystem.setProjectionMatrix(prevProjection, prevProjectionType);
            }
            shaderEspCommandQueue.getSubmitsPerOrder().clear();
        }

        return true;
    }

    private FeatureRenderDispatcher getShaderEspRenderDispatcher() {
        if (mc != null && mc.levelRenderer instanceof LevelRendererAccessor accessor) {
            FeatureRenderDispatcher dispatcher = accessor.combatant$getEntityRenderDispatcher();
            if (dispatcher != null) {
                return dispatcher;
            }
        }
        return getStandaloneShaderEspRenderDispatcher();
    }

    private FeatureRenderDispatcher getStandaloneShaderEspRenderDispatcher() {
        if (shaderEspRenderDispatcher != null) {
            return shaderEspRenderDispatcher;
        }
        if (mc.gameRenderer == null || mc.getModelManager() == null || mc.getAtlasManager() == null || mc.font == null) {
            return null;
        }
        shaderEspRenderBuffers = new RenderBuffers(1);
        shaderEspRenderDispatcher = new FeatureRenderDispatcher(
                shaderEspRenderBuffers,
                mc.getModelManager(),
                mc.getAtlasManager(),
                mc.font,
                mc.gameRenderer.gameRenderState()
        );
        return shaderEspRenderDispatcher;
    }

    private void renderSearchEntityOverlay(UiDrawContext renderer, TextRenderer fallbackTextRenderer, float tickDelta, Vec3 camPos) {
        List<RenderEntry> entries = collectSearchEntityEntries(camPos);
        if (entries.isEmpty()) return;

        entries.sort(Comparator.comparingDouble(RenderEntry::distSq).reversed());

        TextRenderer labelRenderer = ScreenSpaceOverlay2D.labelRenderer(fallbackTextRenderer);
        List<SearchLabelEntry> labels = new ArrayList<>();
        boolean measureStarted = false;
        if (!labelRenderer.isBuilding()) {
            labelRenderer.begin(ScreenSpaceOverlay2D.TEXT_SCALE, true, false);
            measureStarted = true;
        }

        try {
            for (RenderEntry entry : entries) {
                Entity entity = entry.entity();
                AABB box = resolveWorldBox(entity, tickDelta, false);
                ScreenSpaceOverlay2D.ScreenRect rect = ScreenSpaceOverlay2D.projectBoxWithWorldEffects(box, tickDelta);
                if (rect == null) continue;

                ScreenSpaceOverlay2D.LabelEntry label = createSearchEntityLabel(labelRenderer, entity, entry.name(), entry.color(), rect);
                labels.add(new SearchLabelEntry(entry.entity(), entry.distSq(), rect, entry.color(), label));
            }
        } finally {
            if (measureStarted) {
                labelRenderer.end();
            }
        }
        if (labels.isEmpty()) return;

        labels.sort(Comparator.comparingDouble(SearchLabelEntry::distSq).reversed());
        for (SearchLabelEntry entry : labels) {
            renderSearchEntityLabelPass(renderer, labelRenderer, entry);
        }
    }

    private void renderSearchEntityLabelPass(UiDrawContext renderer,
                                             TextRenderer labelRenderer,
                                             SearchLabelEntry entry) {
        ScreenSpaceOverlay2D.ScreenRect rect = entry.rect();
        ScreenSpaceOverlay2D.LabelEntry label = entry.label();
        MatteHudStyle.drawFrame(renderer, rect.minX(), rect.minY(), rect.width(), rect.height(), entry.color(), 1.0f);
        if (shouldRenderHealthBar(entry.entity()) && healthBarInRange(entry.distSq())) {
            drawHealthBar(renderer, rect.minX(), rect.minY(), rect.maxX(), rect.maxY(), entry.entity());
        }
        MatteHudStyle.drawLabelPlate(renderer, label.x(), label.y(), label.totalWidth(), label.height(), 1.0f);

        boolean renderStarted = false;
        if (!labelRenderer.isBuilding()) {
            labelRenderer.begin(ScreenSpaceOverlay2D.TEXT_SCALE);
            renderStarted = true;
        }
        try {
            ScreenSpaceOverlay2D.renderLabels(labelRenderer, List.of(label), false);
        } finally {
            if (renderStarted) {
                labelRenderer.end();
            }
        }
        UiRenderDispatcher.flushBatch(UiFlushReason.EXPLICIT);
    }

    private ScreenSpaceOverlay2D.LabelEntry createSearchEntityLabel(TextRenderer labelRenderer, Entity entity,
                                                                    String name, int baseColor,
                                                                    ScreenSpaceOverlay2D.ScreenRect rect) {
        if (entity instanceof LivingEntity living) {
            PlayerHealthResolver.HealthSnapshot health = PlayerHealthResolver.resolve(living);
            float max = health.maxHealth();
            if (max > 0.0f) {
                float ratio = clamp01(health.totalHealth() / max);
                String hpText = formatHealth(health.totalHealth());
                return ScreenSpaceOverlay2D.createCenteredLabel(
                        labelRenderer,
                        name,
                        hpText,
                        baseColor,
                        withAlpha(healthRgb(ratio), 235),
                        rect
                );
            }
        }
        return ScreenSpaceOverlay2D.createCenteredLabel(labelRenderer, name, baseColor, rect);
    }

    private void draw2DESP(UiDrawContext renderer, Entity entity, float tickDelta, int baseColor, double distSq) {
        AABB box = resolveWorldBox(entity, tickDelta, false);
        ScreenBox screen = project(box, tickDelta);
        if (screen == null) return;

        drawBoxESP(renderer, screen.minX(), screen.minY(), screen.maxX(), screen.maxY(), baseColor);
        if (shouldRenderHealthBar(entity) && healthBarInRange(distSq)) {
            drawHealthBar(renderer, screen.minX(), screen.minY(), screen.maxX(), screen.maxY(), entity);
        }
    }

    private AABB resolveWorldBox(Entity entity, float tickDelta, boolean hitboxExpanded) {
        Vec3 pos = entity.getPosition(tickDelta);
        AABB box = entity.getBoundingBox().move(
                pos.x - entity.getX(),
                pos.y - entity.getY(),
                pos.z - entity.getZ()
        );

        Hitbox hitbox = Modules.get(Hitbox.class);
        if (hitboxExpanded && hitbox != null) {
            box = box.inflate(hitbox.getPadding());
        }

        return new AABB(box.minX, box.minY, box.minZ, box.maxX, box.maxY + AABB_TOP_OFFSET, box.maxZ);
    }

    private ScreenBox project(AABB box, float tickDelta) {
        ScreenSpaceOverlay2D.ScreenRect r = ScreenSpaceOverlay2D.projectBoxWithWorldEffects(box, tickDelta);
        return r == null ? null : new ScreenBox(r.minX(), r.minY(), r.maxX(), r.maxY());
    }

    private void drawBoxESP(UiDrawContext renderer, double minX, double minY, double maxX, double maxY, int baseColor) {
        ColorResolver gradient;
        if (usesCustomFrameColors()) {
            gradient = new AnimatedFrameGradient(COLOR_ALPHA);
        } else {
            int baseRgb = baseColor & 0x00FFFFFF;
            int darkRgb = mixRgb(baseRgb, 0x000000, GRAD_DARKEN);
            int lightRgb = mixRgb(baseRgb, 0xFFFFFF, GRAD_LIGHTEN);
            gradient = new Gradient(
                    withAlpha(lightRgb, COLOR_ALPHA),
                    withAlpha(baseRgb, COLOR_ALPHA),
                    withAlpha(lightRgb, COLOR_ALPHA),
                    withAlpha(darkRgb, COLOR_ALPHA)
            );
        }
        int outline = withAlpha(0x000000, OUTLINE_ALPHA);
        drawOutline(renderer,
                minX - OUTLINE_EXPAND, minY - OUTLINE_EXPAND,
                maxX + OUTLINE_EXPAND, maxY + OUTLINE_EXPAND,
                OUTLINE_THICKNESS, SolidColor.of(outline));

        drawOutline(renderer, minX, minY, maxX, maxY, COLOR_THICKNESS, gradient);
        double innerInset = COLOR_THICKNESS;
        drawOutline(renderer,
                minX + innerInset, minY + innerInset,
                maxX - innerInset, maxY - innerInset,
                OUTLINE_THICKNESS, SolidColor.of(outline));
    }

    private boolean shouldRenderHealthBar(Entity entity) {
        if (!healthBar.get() || is3DBox() || isShaderBox() || !(entity instanceof LivingEntity)) {
            return false;
        }
        if (!(entity instanceof Player player)) {
            return healthBarTargets.get(OPTION_ENTITIES);
        }

        CategoryType type = CategoryService.get(player);
        return switch (type) {
            case STAFF -> healthBarTargets.get(OPTION_STAFF);
            case FRIEND, BEDWARS_SELF -> healthBarTargets.get(OPTION_FRIENDS);
            case ENEMY, BEDWARS_ENEMY -> healthBarTargets.get(OPTION_ENEMIES);
            case DEFAULT -> healthBarTargets.get(OPTION_PLAYERS);
        };
    }

    private boolean healthBarInRange(double distSq) {
        if (!healthBarLimitDistance.get()) {
            return true;
        }
        double maxDist = Math.max(0.0, healthBarDistance.get());
        return distSq <= maxDist * maxDist;
    }

    private void drawHealthBar(UiDrawContext renderer, double x1, double y1, double x2, double y2, Entity entity) {
        if (!(entity instanceof LivingEntity living)) return;
        double height = y2 - y1;
        if (height <= 0.0) return;

        PlayerHealthResolver.HealthSnapshot health = PlayerHealthResolver.resolve(living);
        float max = health.maxHealth();
        if (max <= 0f) return;
        float current = health.totalHealth();
        float ratio = clamp01(current / max);
        float absorption = Math.max(0f, health.absorption());
        float absorptionRatio = clamp01(absorption / max);

        double barX = x1 - HEALTH_BAR_GAP - HEALTH_BAR_WIDTH;
        double barY = y1;

        CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(barX, barY, HEALTH_BAR_WIDTH, height, 0xFF000000));

        double inset = Math.min(HEALTH_BAR_INSET, Math.min(HEALTH_BAR_WIDTH * 0.45, height * 0.1));
        double innerX = barX + inset;
        double innerY = barY + inset;
        double innerW = Math.max(0.0, HEALTH_BAR_WIDTH - inset * 2.0);
        double innerH = Math.max(0.0, height - inset * 2.0);

        double fillH = innerH * ratio;
        if (fillH <= 0.0) return;
        double fillY = innerY + (innerH - fillH);
        if (healthBarGradient.get()) {
            float topT = clamp01((float) (fillH / Math.max(0.0001, innerH)));
            int topRgb = mixRgb(0xFF0000, 0x00FF00, topT);
            int bottomRgb = 0xFF0000;
            CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(
                    innerX, fillY, innerW, fillH,
                    withAlpha(topRgb, HEALTH_ALPHA),
                    withAlpha(topRgb, HEALTH_ALPHA),
                    withAlpha(bottomRgb, HEALTH_ALPHA),
                    withAlpha(bottomRgb, HEALTH_ALPHA)
            ));
        } else {
            int rgb = healthRgb(ratio);
            CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(innerX, fillY, innerW, fillH, withAlpha(rgb, HEALTH_ALPHA)));
        }

        if (absorptionRatio > 0f) {
            float totalRatio = clamp01(current / max);
            double absorbH = innerH * Math.min(absorptionRatio, totalRatio);
            if (absorbH > 0.0) {
                double absorbY = innerY + (innerH - absorbH);
                CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(innerX, absorbY, innerW, absorbH, withAlpha(ABSORB_RGB, HEALTH_ALPHA)));
            }
        }
    }

    private void drawOutline(UiDrawContext renderer, double x1, double y1, double x2, double y2,
                             double thickness, ColorResolver colors) {
        double width = x2 - x1;
        double height = y2 - y1;
        if (width <= 0 || height <= 0 || thickness <= 0.0) return;

        if (isCornerBox()) {
            drawOutlineCorners(renderer, x1, y1, x2, y2, thickness, colors);
            return;
        }

        drawGradientQuad(renderer, x1, y1, x2, y1 + thickness, x1, y1, x2, y2, colors);
        drawGradientQuad(renderer, x1, y2 - thickness, x2, y2, x1, y1, x2, y2, colors);
        drawGradientQuad(renderer, x1, y1, x1 + thickness, y2, x1, y1, x2, y2, colors);
        drawGradientQuad(renderer, x2 - thickness, y1, x2, y2, x1, y1, x2, y2, colors);
    }

    private void drawOutlineCorners(UiDrawContext renderer, double x1, double y1, double x2, double y2,
                                    double thickness, ColorResolver colors) {
        double width = x2 - x1;
        double height = y2 - y1;
        if (width <= 0 || height <= 0) return;

        double seg = Math.min(width, height) * CORNER_SEGMENT_FRACTION;
        double minSeg = thickness * 2.0;
        double segX = Math.min(width * 0.5, Math.max(seg, minSeg));
        double segY = Math.min(height * 0.5, Math.max(seg, minSeg));

        drawCornerSegment(renderer, x1, y1, x1 + segX, y1 + thickness, x1, y1, x2, y2, colors);
        drawCornerSegment(renderer, x1, y1, x1 + thickness, y1 + segY, x1, y1, x2, y2, colors);

        drawCornerSegment(renderer, x2 - segX, y1, x2, y1 + thickness, x1, y1, x2, y2, colors);
        drawCornerSegment(renderer, x2 - thickness, y1, x2, y1 + segY, x1, y1, x2, y2, colors);

        drawCornerSegment(renderer, x1, y2 - thickness, x1 + segX, y2, x1, y1, x2, y2, colors);
        drawCornerSegment(renderer, x1, y2 - segY, x1 + thickness, y2, x1, y1, x2, y2, colors);

        drawCornerSegment(renderer, x2 - segX, y2 - thickness, x2, y2, x1, y1, x2, y2, colors);
        drawCornerSegment(renderer, x2 - thickness, y2 - segY, x2, y2, x1, y1, x2, y2, colors);
    }

    private void drawCornerSegment(UiDrawContext renderer,
                                   double sx1, double sy1, double sx2, double sy2,
                                   double boxX1, double boxY1, double boxX2, double boxY2,
                                   ColorResolver colors) {
        drawGradientQuad(renderer, sx1, sy1, sx2, sy2, boxX1, boxY1, boxX2, boxY2, colors);
    }

    private void drawGradientQuad(UiDrawContext renderer,
                                  double sx1, double sy1, double sx2, double sy2,
                                  double boxX1, double boxY1, double boxX2, double boxY2,
                                  ColorResolver colors) {
        double width = sx2 - sx1;
        double height = sy2 - sy1;
        if (width <= 0.0 || height <= 0.0) return;

        if (colors instanceof AnimatedFrameGradient && usesAnimatedFrameColors()) {
            double major = Math.max(width, height);
            int steps = Math.max(1, Math.min(24, (int) Math.ceil(major / 6.0)));
            if (steps > 1) {
                if (width >= height) {
                    for (int i = 0; i < steps; i++) {
                        double ax1 = sx1 + width * (i / (double) steps);
                        double ax2 = sx1 + width * ((i + 1.0) / steps);
                        drawGradientQuadSingle(renderer, ax1, sy1, ax2, sy2,
                                boxX1, boxY1, boxX2, boxY2, colors);
                    }
                } else {
                    for (int i = 0; i < steps; i++) {
                        double ay1 = sy1 + height * (i / (double) steps);
                        double ay2 = sy1 + height * ((i + 1.0) / steps);
                        drawGradientQuadSingle(renderer, sx1, ay1, sx2, ay2,
                                boxX1, boxY1, boxX2, boxY2, colors);
                    }
                }
                return;
            }
        }

        drawGradientQuadSingle(renderer, sx1, sy1, sx2, sy2,
                boxX1, boxY1, boxX2, boxY2, colors);
    }

    private static void drawGradientQuadSingle(UiDrawContext renderer,
                                               double sx1, double sy1, double sx2, double sy2,
                                               double boxX1, double boxY1, double boxX2, double boxY2,
                                               ColorResolver colors) {
        CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(
                sx1, sy1, sx2 - sx1, sy2 - sy1,
                colors.colorAt(sx1, sy1, boxX1, boxY1, boxX2, boxY2),
                colors.colorAt(sx2, sy1, boxX1, boxY1, boxX2, boxY2),
                colors.colorAt(sx2, sy2, boxX1, boxY1, boxX2, boxY2),
                colors.colorAt(sx1, sy2, boxX1, boxY1, boxX2, boxY2)
        ));
    }

    /** The same phase across position interpolation, walking, teleports and changing AABB sizes. */
    private static float stable3DPhase(Entity entity) {
        UUID id = entity.getUUID();
        long h = id.getMostSignificantBits() ^ Long.rotateLeft(id.getLeastSignificantBits(), 17);
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        return (h & 0xFFFFL) / 65536.0f;
    }

    private void add3DGlowBox(GlowSurfaces.Batch glow, AABB box, int argb, float phase) {
        int rgb = argb & 0x00FFFFFF;
        int fillAlpha = alpha255(box3dFillAlpha.get());
        int outlineAlpha = alpha255(box3dOutlineAlpha.get());
        float gradient = Math.max(0.0f, Math.min(2.5f, box3dGradientStrength.get()));
        if (fillAlpha > 0) {
            glow.boxColored(box,
                    (x, y, z) -> boxGradientColor(rgb, box, x, y, z, fillAlpha, gradient, phase),
                    box3dFaceGlow.get(), true, phase);
        }
        if (outlineAlpha > 0) {
            glow.edges(box,
                    (x, y, z) -> boxGradientColor(rgb, box, x, y, z, outlineAlpha, gradient, phase),
                    box3dLineGlow.get(), box3dLineWidth.get(), phase);
        }
    }

    public boolean shouldRenderHitboxReplacement(Entity entity) {
        if (!isEnabled() || !is3DBox()) return false;
        if (entity == null) return false;
        if (entity instanceof Player player) {
            return shouldRenderPlayer(player) && shouldUseHitboxExpansion(entity);
        }
        return false;
    }

    private boolean shouldUseHitboxExpansion(Entity entity) {
        Hitbox hitbox = Modules.get(Hitbox.class);
        return hitbox != null && hitbox.isReplacementCandidate(entity);
    }

    public boolean shouldLiftNameTagsSection(Player player) {
        return isEnabled() && isNameTagsLiftBoxMode() && shouldRenderPlayer(player);
    }

    private boolean isNameTagsLiftBoxMode() {
        return MODE_FULL.equalsIgnoreCase(boxMode.get())
                || MODE_CORNERS.equalsIgnoreCase(boxMode.get());
    }

    private boolean isShaderSmokeFill() {
        return SHADER_FILL_SMOKE.equalsIgnoreCase(shaderFillStyle.get());
    }

    private boolean isCornerBox() {
        return MODE_CORNERS.equalsIgnoreCase(boxMode.get());
    }

    private boolean is3DBox() {
        return MODE_3D.equalsIgnoreCase(boxMode.get());
    }

    private boolean isShaderBox() {
        return MODE_SHADER.equalsIgnoreCase(boxMode.get());
    }

    @FunctionalInterface
    private interface ColorResolver {
        int colorAt(double x, double y, double boxX1, double boxY1, double boxX2, double boxY2);
    }

    private record RenderEntry(Entity entity, int color, double distSq, String name) {
        RenderEntry(Entity entity, int color, double distSq) {
            this(entity, color, distSq, null);
        }
    }

    private record SearchLabelEntry(Entity entity, double distSq, ScreenSpaceOverlay2D.ScreenRect rect, int color,
                                    ScreenSpaceOverlay2D.LabelEntry label) {
    }

    private record ScreenBox(double minX, double minY, double maxX, double maxY) {
    }

    private record SolidColor(int color) implements ColorResolver {
        static SolidColor of(int color) {
            return new SolidColor(color);
        }

        @Override
        public int colorAt(double x, double y, double boxX1, double boxY1, double boxX2, double boxY2) {
            return color;
        }
    }

    private final class AnimatedFrameGradient implements ColorResolver {
        private final int alpha;

        private AnimatedFrameGradient(int alpha) {
            this.alpha = alpha;
        }

        @Override
        public int colorAt(double x, double y, double boxX1, double boxY1, double boxX2, double boxY2) {
            double width = Math.max(1.0e-6, boxX2 - boxX1);
            double height = Math.max(1.0e-6, boxY2 - boxY1);
            double tx = (x - boxX1) / width;
            double ty = (y - boxY1) / height;
            return customPaletteColor(tx, ty, alpha);
        }
    }

    private record Gradient(int topLeft, int topRight, int bottomRight, int bottomLeft) implements ColorResolver {
        private static double safeRatio(double value, double length) {
            if (length <= 0.0001) return 0.0;
            if (value <= 0.0) return 0.0;
            if (value >= length) return 1.0;
            return value / length;
        }

        @Override
        public int colorAt(double x, double y, double boxX1, double boxY1, double boxX2, double boxY2) {
            double tx = safeRatio(x - boxX1, boxX2 - boxX1);
            double ty = safeRatio(y - boxY1, boxY2 - boxY1);

            int top = mixArgb(topLeft, topRight, (float) tx);
            int bottom = mixArgb(bottomLeft, bottomRight, (float) tx);
            return mixArgb(top, bottom, (float) ty);
        }
    }

    private final class ShaderEspPass implements PostProcessPass, PostProcessBackendResourceOwner {
        @Override
        public boolean isActive() {
            return ESP.this.isEnabled()
                    && ESP.this.isShaderBox()
                    && mc.player != null
                    && mc.level != null;
        }

        @Override
        public Phase getPhase() {
            return Phase.PRE_HAND;
        }

        @Override
        public boolean render(PostProcessExecutionContext execution) {
            if (execution == null || execution.context() == null) return false;
            return ESP.this.renderShaderEsp(
                    execution.source(), execution.destination(), execution.context().tickDelta());
        }

        @Override
        public void prewarm(CombatantRhi rhi) {
            shaderEspComputeBlur.prewarm(rhi);
        }

        @Override
        public void releaseBackendResources(CombatantRhi owner) {
            shaderEspComputeBlur.release(owner);
            destroyShaderBuffers();
            closeShaderEspProjection();
            closeShaderEspRenderDispatcher();
        }
    }
}
