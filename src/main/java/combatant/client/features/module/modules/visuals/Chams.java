/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import combatant.client.config.CommonSetting;
import java.util.List;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.config.values.*;
import combatant.client.features.gui.preview.VisualPreviewRuntime;
import combatant.client.features.gui.preview.WorldRequiredVisualPreview;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.features.theme.Theme;
import combatant.client.features.theme.Themes;
import combatant.client.mixins.iris.IrisHandRendererAccessor;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.entity.HandEffectPipelines;
import combatant.client.render.engine.postprocess.PostProcessBackendResourceOwner;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.postprocess.impl.HandChamsComputeBackend;
import combatant.client.render.engine.postprocess.impl.HandProjectionRenderer;
import combatant.client.util.item.RarityColorUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.HumanoidArm;
import java.util.Map;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.uniform.impl.HandGhostingUniforms;
import combatant.client.render.engine.uniform.impl.HandGlassUniforms;
import combatant.client.render.engine.uniform.impl.HandMetallicUniforms;
import combatant.client.render.engine.uniform.impl.HandRiftUniforms;
import combatant.client.render.engine.uniform.impl.HandSmokeUniforms;
import combatant.client.render.helpers.TickDelta;
import combatant.client.render.iris.IrisRuntime;
import net.irisshaders.iris.pathways.HandRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Util;
import org.joml.Matrix4fc;

@ModuleInfo(id = "chams", displayName = "Chams", category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.chams.description")
public class Chams extends Module implements PostProcessManager.Owner {
    private static final BooleanGroupValue.Member OPTION_GLASS = BooleanGroupValue.Member.of("glass", true);
    private static final BooleanGroupValue.Member OPTION_GLOW = BooleanGroupValue.Member.of("glow", true);
    private static final BooleanGroupValue.Member OPTION_ADDITIVE = BooleanGroupValue.Member.of("additive", false);
    private static final BooleanGroupValue.Member OPTION_FLAME = BooleanGroupValue.Member.of("flame", true);
    private static final BooleanGroupValue.Member OPTION_ITEMS_ONLY = BooleanGroupValue.Member.of("items_only", false);
    @Override
    public java.util.List<PostProcessPass> postProcessPasses() {
        return java.util.List.of(handsPass, ghostingPass);
    }

    private static final int METALLIC_OCCUPANCY_CELL_SIZE = 8;

    private static final String SETTING_HANDS = "hands";
    private static final String SETTING_MODE = "mode";
    private static final String SETTING_FILL = "fill";
    private static final String SETTING_VISUAL_COLOR_SOURCE = "visual_color_source";
    private static final String SETTING_EFFECT_COLOR_SOURCE = "effect_color_source";
    private static final String SETTING_GLOW = "glow";
    private static final String SETTING_GLOW_COLOR = "glow_color";
    private static final String SETTING_GLOW_ALPHA = "glow_alpha";
    private static final String SETTING_GLOW_STRENGTH = "glow_strength";
    private static final String SETTING_SHADOW = "shadow";
    private static final String SETTING_SHADOW_COLOR = "shadow_color";
    private static final String SETTING_SHADOW_ALPHA = "shadow_alpha";
    private static final String SETTING_SHADOW_STRENGTH = "shadow_strength";
    private static final String SETTING_EDGE_WIDTH = "edge_width";
    private static final String SETTING_QUALITY = "quality";
    private static final String SETTING_SMOKE_OCTAVES = "smoke_octaves";
    private static final String SETTING_SMOKE_SPEED = "smoke_speed";
    private static final String SETTING_SMOKE_SCALE = "smoke_scale";
    private static final String SETTING_SMOKE_CONTRAST = "smoke_contrast";
    private static final String SETTING_SMOKE_SWIRL = "smoke_swirl";
    private static final String SETTING_SMOKE_DENSITY = "smoke_density";
    private static final String SETTING_METALLIC_BASE = "metallic_base";
    private static final String SETTING_METALLIC_HIGHLIGHT = "metallic_highlight";
    private static final String SETTING_METALLIC_INTENSITY = "metallic_intensity";
    private static final String SETTING_METALLIC_SHARPNESS = "metallic_sharpness";
    private static final String SETTING_METALLIC_EDGE = "metallic_edge";
    private static final String SETTING_METALLIC_SWEEP_SPEED = "metallic_sweep_speed";
    private static final String SETTING_METALLIC_SWEEP_SCALE = "metallic_sweep_scale";
    private static final String SETTING_METALLIC_BRUSHED_LINES = "metallic_brushed_lines";
    private static final String SETTING_METALLIC_FLAKES = "metallic_flakes";
    private static final String SETTING_METALLIC_PRISM = "metallic_prism";
    private static final String SETTING_RIFT_DISTORTION = "rift_distortion";
    private static final String SETTING_RIFT_FIELD_WIDTH = "rift_field_width";
    private static final String SETTING_RIFT_FLOW_SPEED = "rift_flow_speed";
    private static final String SETTING_RIFT_CAUSTICS = "rift_caustics";
    private static final String SETTING_GHOSTING = "ghosting";
    private static final String SETTING_GHOSTING_STRENGTH = "ghosting_strength";
    private static final String SETTING_GHOSTING_DURATION = "ghosting_duration";
    private static final String SETTING_GHOSTING_BLUR = "ghosting_blur";
    private static final String SETTING_GHOSTING_QUALITY = "ghosting_quality";
    private static final String SETTING_GHOSTING_OCTAVES = "ghosting_octaves";
    private static final String SETTING_GHOSTING_SPEED = "ghosting_speed";
    private static final String SETTING_GHOSTING_SCALE = "ghosting_scale";
    private static final String SETTING_GHOSTING_CONTRAST = "ghosting_contrast";
    private static final String SETTING_GHOSTING_SWIRL = "ghosting_swirl";
    private static final String SETTING_GHOSTING_DENSITY = "ghosting_density";
    private static final String SETTING_GHOSTING_SMOKE = "ghosting_smoke";
    private static final String SETTING_GHOSTING_RINGS = "ghosting_rings";
    private static final String SETTING_GHOSTING_RING_FREQUENCY = "ghosting_ring_frequency";
    private static final String SETTING_GHOSTING_RING_SPEED = "ghosting_ring_speed";
    private static final String SETTING_GHOSTING_GRADIENT_ANGLE = "ghosting_gradient_angle";
    private static final String SETTING_GHOSTING_GRADIENT_SPAN = "ghosting_gradient_span";
    private static final String SETTING_FILL_COLOR_MODE = "fill_color_mode";
    private static final String SETTING_FILL_COLOR_SPEED = "fill_color_speed";
    private static final String SETTING_FILL_COLOR_2 = "fill_color_2";
    private static final String SETTING_FILL_GRADIENT_ANGLE = "fill_gradient_angle";
    private static final String SETTING_FILL_GRADIENT_SPAN = "fill_gradient_span";
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId(SETTING_MODE) private final ModeValue mode =
            new ModeValue("handChamsMode", "Smoke", "Smoke", "Metallic", "Glass", "Rift", "ClearGlass", "GlowOutline", "Flame", "Hologram");

    @SettingId(SETTING_HANDS) private final BooleanValue hands =
            new BooleanValue("chamsHands", true);

    @SettingId(SETTING_FILL) private final RGBAColorValue fillColor =
            new RGBAColorValue("handChamsFillColor", "#66FFFFFF");
    @CommonSetting("render.color_mode") @SettingId(SETTING_FILL_COLOR_MODE) private final EnumValue<AnimatedRenderColors.Mode> fillColorMode = new EnumValue<>("handChamsFillColorMode", AnimatedRenderColors.Mode.STATIC, AnimatedRenderColors.Mode.STATIC, AnimatedRenderColors.Mode.RAINBOW, AnimatedRenderColors.Mode.LIGHT_RAINBOW, AnimatedRenderColors.Mode.SKY, AnimatedRenderColors.Mode.FADE, AnimatedRenderColors.Mode.DOUBLE_COLOR, AnimatedRenderColors.Mode.ANALOGOUS, AnimatedRenderColors.Mode.THEME).visibleWhen(this::hasColorFill);
    @CommonSetting("render.color_speed") @SettingId(SETTING_FILL_COLOR_SPEED) private final NumberValue<Integer> fillColorSpeed = new NumberValue<Integer>("handChamsFillColorSpeed", 18, 2, 54).visibleWhen(() -> hasColorFill() && AnimatedRenderColors.animated(fillColorMode.get()));
    @CommonSetting("render.secondary_color") @SettingId(SETTING_FILL_COLOR_2) private final RGBAColorValue fillColor2 = new RGBAColorValue("handChamsFillColor2", "#669CF4FF").visibleWhen(() -> hasColorFill() && AnimatedRenderColors.usesSecondary(fillColorMode.get()));
    @CommonSetting("gradient_angle") @SettingId(SETTING_FILL_GRADIENT_ANGLE) private final NumberValue<Float> fillGradientAngle = new NumberValue<Float>("handChamsFillGradientAngle", 90.0f, 0.0f, 360.0f).visibleWhen(() -> hasColorFill() && fillColorMode.get() != AnimatedRenderColors.Mode.STATIC
                    && fillColorMode.get() != AnimatedRenderColors.Mode.THEME);
    @CommonSetting("gradient_span") @SettingId(SETTING_FILL_GRADIENT_SPAN) private final NumberValue<Float> fillGradientSpan = new NumberValue<Float>("handChamsFillGradientSpan", 1.0f, 0.25f, 4.0f).visibleWhen(() -> hasColorFill() && fillColorMode.get() != AnimatedRenderColors.Mode.STATIC
                    && fillColorMode.get() != AnimatedRenderColors.Mode.THEME);

    @SettingId(SETTING_VISUAL_COLOR_SOURCE) private final ModeValue visualColorSource =
            new ModeValue("handChamsVisualColorSource", "Custom", "Custom", "Theme").visibleWhen(() -> hasSurfaceEffects() || isProjectionMode());
    @SettingId(SETTING_METALLIC_BASE) private final RGBColorValue metallicBase =
            new RGBColorValue("handChamsMetallicBase", "#B0B4BA").visibleWhen(this::isCustomMetallicVisualColor);
    @SettingId(SETTING_METALLIC_HIGHLIGHT) private final RGBColorValue metallicHighlight =
            new RGBColorValue("handChamsMetallicHighlight", "#FFFFFF").visibleWhen(this::isCustomMetallicVisualColor);
    @SettingId(SETTING_EFFECT_COLOR_SOURCE) private final ModeValue effectColorSource =
            new ModeValue("handChamsEffectColorSource", "Theme", "Material", "Theme", "Custom").visibleWhen(this::hasSurfaceEffects);
    @SettingId(SETTING_GLOW_COLOR) private final RGBColorValue glowColor =
            new RGBColorValue("handChamsGlowColor", "#87DFFF").visibleWhen(this::isCustomEffectColor);
    @SettingId(SETTING_SHADOW_COLOR) private final RGBColorValue shadowColor =
            new RGBColorValue("handChamsShadowColor", "#10131A").visibleWhen(this::isCustomEffectColor);
    @SettingId(SETTING_GLOW) private final BooleanValue glow =
            new BooleanValue("handChamsGlow", true).visibleWhen(this::hasSurfaceEffects);
    @SettingId(SETTING_GLOW_ALPHA) private final NumberValue<Float> glowAlpha =
            new NumberValue<Float>("handChamsGlowAlpha", 0.72f, 0.0f, 1.0f).visibleWhen(this::isGlowVisible);
    @SettingId(SETTING_GLOW_STRENGTH) private final NumberValue<Float> glowStrength =
            new NumberValue<Float>("handChamsGlowStrength", 1.15f, 0.0f, 6.0f).visibleWhen(this::isGlowVisible);
    @SettingId(SETTING_SHADOW) private final BooleanValue shadow =
            new BooleanValue("handChamsShadow", true).visibleWhen(this::hasSurfaceEffects);
    @SettingId(SETTING_SHADOW_ALPHA) private final NumberValue<Float> shadowAlpha =
            new NumberValue<Float>("handChamsShadowAlpha", 0.48f, 0.0f, 1.0f).visibleWhen(this::isShadowVisible);
    @SettingId(SETTING_SHADOW_STRENGTH) private final NumberValue<Float> shadowStrength =
            new NumberValue<Float>("handChamsShadowStrength", 1.0f, 0.0f, 4.0f).visibleWhen(this::isShadowVisible);
    @SettingId(SETTING_EDGE_WIDTH) private final NumberValue<Float> edgeWidth =
            new NumberValue<Float>("handChamsEdgeWidth", 10.0f, 0.0f, 36.0f).visibleWhen(this::isEdgeMaterialMode);
    @SettingId(SETTING_QUALITY) private final NumberValue<Integer> quality =
            new NumberValue<Integer>("handChamsQuality", 2, 1, 4).visibleWhen(this::isHandEffectMode);
    @SettingId(SETTING_SMOKE_OCTAVES) private final NumberValue<Integer> smokeOctaves =
            new NumberValue<Integer>("handChamsSmokeOctaves", 4, 1, 6).visibleWhen(this::isSmokeMode);
    @SettingId(SETTING_SMOKE_SPEED) private final NumberValue<Float> smokeSpeed =
            new NumberValue<Float>("chamsSmokeSpeed", 0.72f, 0.0f, 3.0f).visibleWhen(this::isSmokeMode);
    @SettingId(SETTING_SMOKE_SCALE) private final NumberValue<Float> smokeScale =
            new NumberValue<Float>("handChamsSmokeScale", 4.4f, 1.0f, 12.0f).visibleWhen(this::isSmokeMode);
    @SettingId(SETTING_SMOKE_CONTRAST) private final NumberValue<Float> smokeContrast =
            new NumberValue<Float>("handChamsSmokeContrast", 1.12f, 0.35f, 2.4f).visibleWhen(this::isSmokeMode);
    @SettingId(SETTING_SMOKE_SWIRL) private final NumberValue<Float> smokeSwirl =
            new NumberValue<Float>("handChamsSmokeSwirl", 0.85f, 0.0f, 2.5f).visibleWhen(this::isSmokeMode);
    @SettingId(SETTING_SMOKE_DENSITY) private final NumberValue<Float> smokeDensity =
            new NumberValue<Float>("handChamsSmokeDensity", 1.0f, 0.2f, 2.5f).visibleWhen(this::isSmokeMode);
    @SettingId(SETTING_METALLIC_INTENSITY) private final NumberValue<Float> metallicIntensity =
            new NumberValue<Float>("handChamsMetallicIntensity", 1.35f, 0.0f, 5.0f).visibleWhen(this::isMetallicMode);
    @SettingId(SETTING_METALLIC_SHARPNESS) private final NumberValue<Float> metallicSharpness =
            new NumberValue<Float>("handChamsMetallicSharpness", 2.2f, 0.35f, 10.0f).visibleWhen(this::isMetallicMode);
    @SettingId(SETTING_METALLIC_EDGE) private final NumberValue<Float> metallicEdge =
            new NumberValue<Float>("handChamsMetallicEdge", 1.25f, 0.0f, 4.0f).visibleWhen(this::isMetallicMode);
    @SettingId(SETTING_METALLIC_SWEEP_SPEED) private final NumberValue<Float> metallicSweepSpeed =
            new NumberValue<Float>("handChamsMetallicSweepSpeed", 1.15f, 0.0f, 5.0f).visibleWhen(this::isMetallicMode);
    @SettingId(SETTING_METALLIC_SWEEP_SCALE) private final NumberValue<Float> metallicSweepScale =
            new NumberValue<Float>("handChamsMetallicSweepScale", 10.0f, 1.0f, 36.0f).visibleWhen(this::isMetallicMode);
    @SettingId(SETTING_METALLIC_BRUSHED_LINES) private final NumberValue<Float> metallicBrushedLines =
            new NumberValue<Float>("handChamsMetallicBrushedLines", 0.55f, 0.0f, 1.0f).visibleWhen(this::isMetallicMode);
    @SettingId(SETTING_METALLIC_FLAKES) private final NumberValue<Float> metallicFlakes =
            new NumberValue<Float>("handChamsMetallicFlakes", 0.25f, 0.0f, 1.0f).visibleWhen(this::isMetallicMode);
    @SettingId(SETTING_METALLIC_PRISM) private final NumberValue<Float> metallicPrism =
            new NumberValue<Float>("handChamsMetallicPrism", 0.18f, 0.0f, 1.0f).visibleWhen(this::isMetallicMode);
    @SettingId("outline_color_source") private final ModeValue outlineColorSource = new ModeValue("handChamsOutlineColorSource", "Theme", "Theme", "Palette").visibleWhen(this::hasOutlineEffect);
    @SettingId("outline_effects") private final BooleanGroupValue outlineEffects = new BooleanGroupValue("handChamsOutlineEffects", List.of(OPTION_GLASS, OPTION_GLOW, OPTION_ADDITIVE)).visibleWhen(this::isGlowOutlineMode);
    @SettingId("outline_mode") private final ModeValue outlineMode = new ModeValue("handChamsOutlineMode", "Glow", "Glow", "Outline", "Both").visibleWhen(this::hasOutlineEffect);
    @SettingId("outline_radius") private final NumberValue<Float> outlineRadius = new NumberValue<Float>("handChamsOutlineRadius", 6.0f, 1.0f, 12.0f).visibleWhen(this::hasOutlineGlow);
    @SettingId("outline_strength") private final NumberValue<Float> outlineStrength = new NumberValue<Float>("handChamsOutlineStrength", 1.8f, 0.1f, 3.0f).visibleWhen(this::hasOutlineGlow);
    @SettingId("outline_width") private final NumberValue<Float> outlineWidth = new NumberValue<Float>("handChamsOutlineWidth", 0.3f, 0.1f, 0.5f).visibleWhen(() -> hasOutlineEffect() && !"Glow".equals(outlineMode.get()));
    @SettingId("flame_effects") private final BooleanGroupValue flameEffects = new BooleanGroupValue("handChamsFlameEffects", List.of(OPTION_GLASS, OPTION_FLAME, OPTION_ITEMS_ONLY)).visibleWhen(this::isFlameMode);
    @SettingId("flame_color_source") private final ModeValue flameColorSource = new ModeValue("handChamsFlameColorSource", "Rarity", "Rarity", "Palette").visibleWhen(this::hasFlameEffect);
    @SettingId("flame_strength") private final NumberValue<Float> flameStrength = new NumberValue<Float>("handChamsFlameStrength", 0.85f, 0.0f, 2.0f).visibleWhen(this::hasFlameEffect);
    @SettingId("flame_rise") private final NumberValue<Float> flameRise = new NumberValue<Float>("handChamsFlameRise", 0.0f, 0.0f, 2.0f).visibleWhen(this::hasFlameEffect);
    @SettingId("flame_wobble") private final NumberValue<Float> flameWobble = new NumberValue<Float>("handChamsFlameWobble", 0.65f, 0.0f, 2.0f).visibleWhen(this::hasFlameEffect);
    @SettingId("flame_length") private final NumberValue<Float> flameLength = new NumberValue<Float>("handChamsFlameLength", 0.95f, 0.1f, 2.5f).visibleWhen(this::hasFlameEffect);
    @SettingId("flame_brightness") private final NumberValue<Float> flameBrightness = new NumberValue<Float>("handChamsFlameBrightness", 0.9f, 0.0f, 2.0f).visibleWhen(this::hasFlameEffect);
    @SettingId("hologram_opacity") private final NumberValue<Float> hologramOpacity = new NumberValue<Float>("handChamsHologramOpacity", 1.0f, 0.0f, 1.0f).visibleWhen(this::isHologramMode);
    @SettingId("hologram_transparency") private final NumberValue<Float> hologramTransparency = new NumberValue<Float>("handChamsHologramTransparency", 0.0f, 0.0f, 1.0f).visibleWhen(this::isHologramMode);
    @SettingId("hologram_scanlines") private final NumberValue<Float> hologramScanlines = new NumberValue<Float>("handChamsHologramScanlines", 4.0f, 0.0f, 4.0f).visibleWhen(this::isHologramMode);
    @SettingId("hologram_scan_speed") private final NumberValue<Float> hologramScanSpeed = new NumberValue<Float>("handChamsHologramScanSpeed", 4.0f, 0.0f, 4.0f).visibleWhen(() -> isHologramMode() && hologramScanlines.get() > 0.0f);
    @SettingId("hologram_glitch") private final NumberValue<Float> hologramGlitch = new NumberValue<Float>("handChamsHologramGlitch", 0.52f, 0.0f, 1.0f).visibleWhen(this::isHologramMode);
    @SettingId("hologram_flicker") private final NumberValue<Float> hologramFlicker = new NumberValue<Float>("handChamsHologramFlicker", 0.2f, 0.0f, 1.0f).visibleWhen(this::isHologramMode);
    @SettingId("clear_glass_saturation") private final NumberValue<Float> clearGlassSaturation = new NumberValue<Float>("handChamsClearGlassSaturation", 1.45f, 0.0f, 3.0f).visibleWhen(this::usesProjectionGlass);
    @SettingId("clear_glass_brightness") private final NumberValue<Float> clearGlassBrightness = new NumberValue<Float>("handChamsClearGlassBrightness", 0.78f, 0.0f, 1.0f).visibleWhen(this::usesProjectionGlass);
    @SettingId("clear_glass_distortion") private final NumberValue<Float> clearGlassDistortion = new NumberValue<Float>("handChamsClearGlassDistortion", 1.2f, 0.0f, 5.0f).visibleWhen(this::usesProjectionGlass);
    @SettingId("clear_glass_tint_source") private final ModeValue clearGlassTintSource = new ModeValue("handChamsClearGlassTintSource", "Theme", "Theme", "Palette").visibleWhen(this::usesProjectionGlass);
    @SettingId("clear_glass_tint") private final NumberValue<Float> clearGlassTint = new NumberValue<Float>("handChamsClearGlassTint", 0.22f, 0.0f, 1.0f).visibleWhen(this::usesProjectionGlass);
    @SettingId("clear_glass_blur") private final NumberValue<Float> clearGlassBlur = new NumberValue<Float>("handChamsClearGlassBlur", 8.0f, 0.0f, 24.0f).visibleWhen(this::usesProjectionGlass);
    @SettingId(SETTING_RIFT_DISTORTION) private final NumberValue<Float> riftDistortion =
            new NumberValue<Float>("handChamsRiftDistortion", 9.0f, 0.0f, 24.0f).visibleWhen(this::isRiftMode);
    @SettingId(SETTING_RIFT_FIELD_WIDTH) private final NumberValue<Float> riftFieldWidth =
            new NumberValue<Float>("handChamsRiftFieldWidth", 30.0f, 6.0f, 72.0f).visibleWhen(this::isRiftMode);
    @SettingId(SETTING_RIFT_FLOW_SPEED) private final NumberValue<Float> riftFlowSpeed =
            new NumberValue<Float>("handChamsRiftFlowSpeed", 0.78f, 0.0f, 3.0f).visibleWhen(this::isRiftMode);
    @SettingId(SETTING_RIFT_CAUSTICS) private final NumberValue<Float> riftCaustics =
            new NumberValue<Float>("handChamsRiftCaustics", 1.15f, 0.0f, 3.0f).visibleWhen(this::isRiftMode);

    @SettingId(SETTING_GHOSTING) private final BooleanValue ghosting =
            new BooleanValue("handChamsGhosting", false);
    @CommonSetting("render.color_mode") @SettingId("ghosting_color_mode") private final EnumValue<AnimatedRenderColors.Mode> ghostingColorMode = new EnumValue<>("handChamsGhostingColorMode", AnimatedRenderColors.Mode.STATIC, AnimatedRenderColors.Mode.STATIC, AnimatedRenderColors.Mode.RAINBOW, AnimatedRenderColors.Mode.LIGHT_RAINBOW, AnimatedRenderColors.Mode.SKY, AnimatedRenderColors.Mode.FADE, AnimatedRenderColors.Mode.DOUBLE_COLOR, AnimatedRenderColors.Mode.ANALOGOUS, AnimatedRenderColors.Mode.THEME).visibleWhen(this::isGhostingVisible);
    @CommonSetting("render.color_speed") @SettingId("ghosting_color_speed") private final NumberValue<Integer> ghostingColorSpeed = new NumberValue<Integer>("handChamsGhostingColorSpeed", 18, 2, 54).visibleWhen(() -> isGhostingVisible() && AnimatedRenderColors.animated(ghostingColorMode.get()));
    @CommonSetting("render.primary_color") @SettingId("ghosting_color") private final RGBAColorValue ghostingColor = new RGBAColorValue("handChamsGhostingColor", "#B05CFFE6").visibleWhen(this::isGhostingVisible);
    @CommonSetting("render.secondary_color") @SettingId("ghosting_color_2") private final RGBAColorValue ghostingColor2 = new RGBAColorValue("handChamsGhostingColor2", "#A04D8CFF").visibleWhen(() -> isGhostingVisible() && AnimatedRenderColors.usesSecondary(ghostingColorMode.get()));
    @CommonSetting("gradient_angle") @SettingId(SETTING_GHOSTING_GRADIENT_ANGLE) private final NumberValue<Float> ghostingGradientAngle = new NumberValue<Float>("handChamsGhostingGradientAngle", 90.0f, 0.0f, 360.0f).visibleWhen(() -> isGhostingVisible() && ghostingColorMode.get() != AnimatedRenderColors.Mode.STATIC
                    && ghostingColorMode.get() != AnimatedRenderColors.Mode.THEME);
    @CommonSetting("gradient_span") @SettingId(SETTING_GHOSTING_GRADIENT_SPAN) private final NumberValue<Float> ghostingGradientSpan = new NumberValue<Float>("handChamsGhostingGradientSpan", 1.0f, 0.25f, 4.0f).visibleWhen(() -> isGhostingVisible() && ghostingColorMode.get() != AnimatedRenderColors.Mode.STATIC
                    && ghostingColorMode.get() != AnimatedRenderColors.Mode.THEME);
    @SettingId(SETTING_GHOSTING_STRENGTH) private final NumberValue<Float> ghostingStrength = new NumberValue<Float>("handChamsGhostingStrength", 1.0f, 0.0f, 3.0f).visibleWhen(this::isGhostingVisible);
    @SettingId(SETTING_GHOSTING_DURATION) private final NumberValue<Float> ghostingDuration = new NumberValue<Float>("handChamsGhostingDuration", 0.28f, 0.05f, 1.25f).visibleWhen(this::isGhostingVisible);
    @SettingId(SETTING_GHOSTING_BLUR) private final NumberValue<Float> ghostingBlur = new NumberValue<Float>("handChamsGhostingBlur", 3.0f, 0.0f, 12.0f).visibleWhen(this::isGhostingVisible);
    @SettingId(SETTING_GHOSTING_QUALITY) private final ModeValue ghostingQuality = new ModeValue("handChamsGhostingQuality", "Balanced", "Performance", "Balanced", "High", "Ultra").visibleWhen(this::isGhostingVisible);
    @SettingId(SETTING_GHOSTING_OCTAVES) private final NumberValue<Integer> ghostingOctaves = new NumberValue<Integer>("handChamsGhostingOctaves", 3, 1, 6).visibleWhen(this::isGhostingVisible);
    @SettingId(SETTING_GHOSTING_SPEED) private final NumberValue<Float> ghostingSpeed = new NumberValue<Float>("handChamsGhostingSpeed", 0.65f, 0.0f, 3.0f).visibleWhen(this::isGhostingVisible);
    @SettingId(SETTING_GHOSTING_SCALE) private final NumberValue<Float> ghostingScale = new NumberValue<Float>("handChamsGhostingScale", 3.4f, 0.5f, 12.0f).visibleWhen(this::isGhostingVisible);
    @SettingId(SETTING_GHOSTING_CONTRAST) private final NumberValue<Float> ghostingContrast = new NumberValue<Float>("handChamsGhostingContrast", 1.1f, 0.35f, 2.4f).visibleWhen(this::isGhostingVisible);
    @SettingId(SETTING_GHOSTING_SWIRL) private final NumberValue<Float> ghostingSwirl = new NumberValue<Float>("handChamsGhostingSwirl", 0.8f, 0.0f, 3.0f).visibleWhen(this::isGhostingVisible);
    @SettingId(SETTING_GHOSTING_DENSITY) private final NumberValue<Float> ghostingDensity = new NumberValue<Float>("handChamsGhostingDensity", 1.0f, 0.2f, 2.5f).visibleWhen(this::isGhostingVisible);

    @SettingId(SETTING_GHOSTING_SMOKE) private final NumberValue<Float> ghostingSmoke = new NumberValue<Float>("handChamsGhostingSmoke", 0.9f, 0.0f, 2.0f).visibleWhen(this::isGhostingVisible);
    @SettingId(SETTING_GHOSTING_RINGS) private final NumberValue<Float> ghostingRings = new NumberValue<Float>("handChamsGhostingRings", 0.0f, 0.0f, 2.0f).visibleWhen(this::isGhostingVisible);
    @SettingId(SETTING_GHOSTING_RING_FREQUENCY) private final NumberValue<Float> ghostingRingFrequency = new NumberValue<Float>("handChamsGhostingRingFrequency", 7.0f, 1.0f, 18.0f).visibleWhen(() -> isGhostingVisible() && ghostingRings.get() > 0.0f);
    @SettingId(SETTING_GHOSTING_RING_SPEED) private final NumberValue<Float> ghostingRingSpeed = new NumberValue<Float>("handChamsGhostingRingSpeed", 0.65f, 0.0f, 3.0f).visibleWhen(() -> isGhostingVisible() && ghostingRings.get() > 0.0f);

    private final HandChamsComputeBackend chamsCompute = new HandChamsComputeBackend();
    private final PostProcessPass handsPass = new HandsPass();
    private final PostProcessPass ghostingPass = new GhostingPass();
    private TextureTarget handMask;
    private TextureTarget metallicOccupancyRaw;
    private TextureTarget metallicOccupancyDilated;
    private GpuSampler handMaskSampler;
    private TextureTarget ghostHistoryRead;
    private TextureTarget ghostHistoryWrite;
    private int bufferW = -1;
    private int bufferH = -1;
    private int metallicOccupancyW = -1;
    private int metallicOccupancyH = -1;
    private int ghostBufferW = -1;
    private int ghostBufferH = -1;
    private final HandProjectionRenderer handProjection = new HandProjectionRenderer();
    private GpuTextureView clearGlassScene;
    private long clearGlassSceneFrame = Long.MIN_VALUE;
    private boolean maskReady;
    private boolean ghostMaskReady;
    private boolean ghostHistoryNeedsClear = true;
    private boolean ghostComputeNeedsReset = true;
    private RenderBuffers handMaskRenderBuffers;
    private FeatureRenderDispatcher handMaskFeatureDispatcher;
    private final java.util.ArrayList<SubmitNode> handSnapshotScratch = new java.util.ArrayList<>(32);

    private static float channel(int argb, int shift) {
        return ((argb >> shift) & 0xFF) / 255.0f;
    }

    private static float clamp01(float v) {
        if (v < 0.0f) return 0.0f;
        if (v > 1.0f) return 1.0f;
        return v;
    }

    private static int forceOpaque(int argb) {
        return 0xFF000000 | (argb & 0x00FFFFFF);
    }

    private static int mixRgb(int a, int b, float t) {
        t = clamp01(t);
        int ar = (a >>> 16) & 0xFF;
        int ag = (a >>> 8) & 0xFF;
        int ab = a & 0xFF;
        int br = (b >>> 16) & 0xFF;
        int bg = (b >>> 8) & 0xFF;
        int bb = b & 0xFF;
        int rr = Math.round(ar + (br - ar) * t);
        int rg = Math.round(ag + (bg - ag) * t);
        int rb = Math.round(ab + (bb - ab) * t);
        return 0xFF000000 | (rr << 16) | (rg << 8) | rb;
    }

    public boolean isActive() {
        return isEnabled() && mc.player != null && mc.level != null;
    }

    @Override
    public void onDisable() {
        clearGlassScene = null;
        handProjection.close();
        maskReady = false;
        ghostMaskReady = false;
        ghostHistoryNeedsClear = true;
        ghostComputeNeedsReset = true;
        chamsCompute.close();
        closeMetallicOccupancyBuffers();
        closeStandaloneHandRenderer();
    }

    @Override
    public void onTick() {
        if (!hasFlameEffect() || !hands.get() || !isFirstPersonHandContext() || !isActive()) {
            handProjection.invalidate();
        }
        // Do not carry a stale temporal silhouette across modes where no first-person hand mask
        // is being produced. Buffers are cleared lazily when Ghosting becomes active again.
        if (!hands.get() || !ghosting.get() || !isFirstPersonHandContext()) {
            ghostMaskReady = false;
            ghostHistoryNeedsClear = true;
            ghostComputeNeedsReset = true;
            chamsCompute.invalidateGhostHistory();
        }
    }

    private FeatureRenderDispatcher getStandaloneHandFeatureDispatcher() {
        if (handMaskFeatureDispatcher != null) {
            return handMaskFeatureDispatcher;
        }
        if (mc.gameRenderer == null || mc.getModelManager() == null || mc.getAtlasManager() == null || mc.font == null) {
            return null;
        }
        handMaskRenderBuffers = new RenderBuffers(1);
        handMaskFeatureDispatcher = new FeatureRenderDispatcher(
                handMaskRenderBuffers,
                mc.getModelManager(),
                mc.getAtlasManager(),
                mc.font,
                mc.gameRenderer.gameRenderState()
        );
        return handMaskFeatureDispatcher;
    }

    private void endStandaloneHandFrame() {
        if (handMaskRenderBuffers != null) {
            handMaskRenderBuffers.endFrame();
        }
    }

    private void closeStandaloneHandRenderer() {
        if (handMaskFeatureDispatcher != null) {
            handMaskFeatureDispatcher.close();
            handMaskFeatureDispatcher = null;
        }
        if (handMaskRenderBuffers != null) {
            handMaskRenderBuffers.close();
            handMaskRenderBuffers = null;
        }
    }

    public boolean renderHandMask(GameRenderer renderer, CameraRenderState cameraRenderState, float tickDelta, Matrix4fc positionMatrix) {
        if (!isActiveForHandRender() || mc.player == null || mc.level == null || !hands.get()
                || !shouldRenderHand() || !isFirstPersonHandContext() || renderer == null
                || positionMatrix == null) return false;

        // 26.3 no longer routes render passes through RenderSystem global target overrides.
        // Submit the exact first-person feature scene into our own mask attachments instead.
        var playerState = renderer.gameRenderState().levelRenderState.playerRenderState;
        PoseStack handPose = new PoseStack();
        handPose.mulPose(positionMatrix);
        SubmitNodeStorage handStorage = new SubmitNodeStorage();
        ViewModel viewModel = Modules.get(ViewModel.class);
        boolean hmiReplay = viewModel != null && viewModel.beginHmiReplayPass();
        try {
            renderer.firstPersonHandsAndItemsRenderer.submitHandsWithItems(
                    tickDelta, handPose, handStorage, playerState, playerState.firstPersonHandsAndItems);
            return renderPreparedHandScene(handStorage);
        } finally {
            if (hmiReplay) viewModel.endHmiReplayPass();
        }
    }

    public SubmitNodeStorage snapshotPreparedHandScene(SubmitNodeStorage storage) {
        // prepareFrame() consumes/clears its SubmitNodeStorage. Chams must never feed
        // Minecraft's live hand storage into the auxiliary mask dispatcher, otherwise the real
        // vanilla hand pass that follows has no submits left to draw.
        if (IrisRuntime.isShaderpackRendererActive() && !VisualPreviewRuntime.isRenderingSubject()) return null;
        if (!isActiveForHandRender() || mc.player == null || mc.level == null) return null;
        if (storage == null || !hands.get() || !shouldRenderHand()) return null;
        if (!isFirstPersonHandContext()) return null;

        {
            SubmitNodeStorage snapshot = new SubmitNodeStorage();
            for (var entry : storage.getSubmitsPerOrder().int2ObjectEntrySet()) {
                SubmitNodeCollection sourceCollection = entry.getValue();
                SubmitNodeCollection targetCollection = snapshot.order(entry.getIntKey());

                var sourcePhases = sourceCollection.allPhases();
                var targetPhases = targetCollection.allPhases();
                if (sourcePhases.size() != targetPhases.size()) {
                    // A mod injected a phase asymmetrically. Do not risk consuming/corrupting the live
                    // hand storage; simply skip Chams for this frame.
                    return null;
                }

                for (int i = 0; i < sourcePhases.size(); i++) {
                    FeatureRenderPhase<?> source = sourcePhases.get(i);
                    if (!source.isEmpty()) copyPhase(source, targetPhases.get(i));
                }
            }
            return snapshot;
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void copyPhase(FeatureRenderPhase<?> source, FeatureRenderPhase<?> target) {
        // sortInto consumes the source phase's submissions. Restore the same SubmitNode objects
        // after copying them to the mask phase so the vanilla hand pass can still draw them.
        handSnapshotScratch.clear();
        source.sortInto((submit, strictlyOrdered) -> handSnapshotScratch.add(submit));

        FeatureRenderPhase rawSource = source;
        FeatureRenderPhase rawTarget = target;
        for (SubmitNode submit : handSnapshotScratch) {
            rawSource.submit(submit);
            rawTarget.submit(submit);
        }
        handSnapshotScratch.clear();
    }

    public boolean renderPreparedHandScene(SubmitNodeStorage storage) {
        // The storage passed here is an isolated snapshot. Minecraft's original hand storage has
        // already been rendered to the scene by the vanilla dispatcher before this method runs.
        if (IrisRuntime.isShaderpackRendererActive() && !VisualPreviewRuntime.isRenderingSubject()) return false;
        if (!isActiveForHandRender() || mc.player == null || mc.level == null) return false;
        if (storage == null) return false;
        if (!hands.get() || !shouldRenderHand()) return false;
        if (!isFirstPersonHandContext()) return false;

        maskReady = false;
        ensureBuffers();
        if (handMask == null || handMask.getColorTexture() == null) return false;

        var encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.clearColorTexture(handMask.getColorTexture(), new org.joml.Vector4f(0.0f, 0.0f, 0.0f, 0.0f));
        if (handMask.getDepthTexture() != null) {
            encoder.clearDepthTexture(handMask.getDepthTexture(), 0.0);
        }

        FeatureRenderDispatcher maskDispatcher = getStandaloneHandFeatureDispatcher();
        if (maskDispatcher == null) return false;

        boolean prevRendering3D = RenderState.rendering3D;
        RenderState.rendering3D = true;
        try {
            combatant.client.render.engine.renderer.FeatureTargetRenderer.render(
                    "combatant:chams-hand-mask", maskDispatcher, storage,
                    handMask.getColorTextureView(), handMask.getDepthTextureView(),
                    combatant.client.render.engine.renderer.FeatureTargetRenderer.Selection.ALL);
            // Imported PlayerModel arms are drawn directly by the GPU renderer and
            // never enter the vanilla submits copied above.
            combatant.client.features.playermodel.PlayerModelGpuRenderer.renderHandMask(
                    handMask.getColorTextureView(), handMask.getDepthTextureView());
            markHandMaskReady();
        } finally {
            endStandaloneHandFrame();
            RenderState.rendering3D = prevRendering3D;
        }

        return true;
    }

    public boolean renderIrisHandMask(GameRenderer renderer,
                                      CameraRenderState cameraRenderState,
                                      Matrix4fc positionMatrix,
                                      float tickDelta) {
        if (!IrisRuntime.isShaderpackRendererActive() || !isActiveForHandRender() || mc.player == null || mc.level == null) {
            return false;
        }
        if (!hands.get() || !shouldRenderHand() || !isFirstPersonHandContext()) {
            return false;
        }
        if (renderer == null || cameraRenderState == null || positionMatrix == null) {
            return false;
        }

        FeatureRenderDispatcher dispatcher = getStandaloneHandFeatureDispatcher();
        if (dispatcher == null) {
            return false;
        }

        maskReady = false;
        ensureBuffers();
        if (handMask == null || handMask.getColorTexture() == null) {
            return false;
        }

        var encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.clearColorTexture(handMask.getColorTexture(), new org.joml.Vector4f(0.0f, 0.0f, 0.0f, 0.0f));
        if (handMask.getDepthTexture() != null) {
            encoder.clearDepthTexture(handMask.getDepthTexture(), 0.0);
        }

        boolean prevRendering3D = RenderState.rendering3D;
        boolean previousSolidPhase = HandRenderer.INSTANCE.isRenderingSolid();
        RenderState.rendering3D = true;
        RenderSystem.backupProjectionMatrix();
        ViewModel viewModel = Modules.get(ViewModel.class);
        boolean hmiReplay = false;
        try {
            hmiReplay = viewModel != null && viewModel.beginHmiReplayPass();
            renderIrisHandMaskPhase(renderer, cameraRenderState, positionMatrix, dispatcher, tickDelta, true);
            renderIrisHandMaskPhase(renderer, cameraRenderState, positionMatrix, dispatcher, tickDelta, false);
            // Iris' replay also sends custom arms straight to the RHI instead of
            // the feature dispatcher. Use the camera/projection captured for the
            // visible first-person hand pass, not the shaderpack's world matrices.
            combatant.client.features.playermodel.PlayerModelGpuRenderer.renderHandMask(
                    handMask.getColorTextureView(), handMask.getDepthTextureView());
        } finally {
            try {
                if (hmiReplay) viewModel.endHmiReplayPass();
            } finally {
                ((IrisHandRendererAccessor) HandRenderer.INSTANCE).combatant$setRenderingSolid(previousSolidPhase);
                RenderSystem.restoreProjectionMatrix();
                RenderState.rendering3D = prevRendering3D;
            }
        }

        markHandMaskReady();
        return true;
    }

    private void renderIrisHandMaskPhase(GameRenderer renderer,
                                          CameraRenderState cameraRenderState,
                                          Matrix4fc positionMatrix,
                                          FeatureRenderDispatcher dispatcher,
                                          float tickDelta,
                                          boolean solidPhase) {
        IrisHandRendererAccessor irisHand = (IrisHandRendererAccessor) HandRenderer.INSTANCE;
        irisHand.combatant$setRenderingSolid(solidPhase);

        PoseStack handMatrices = irisHand.combatant$invokeSetupGlState(renderer, cameraRenderState, positionMatrix, tickDelta);
        handMatrices.pushPose();
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        try {
            modelView.set(handMatrices.last().pose());

            SubmitNodeStorage handSubmits = new SubmitNodeStorage();
            var playerState = renderer.gameRenderState().levelRenderState.playerRenderState;
            // Iris hands are submitted through the vanilla first-person hand renderer in this integration.
            renderer.firstPersonHandsAndItemsRenderer.submitHandsWithItems(
                    tickDelta, new PoseStack(), handSubmits,
                    playerState, playerState.firstPersonHandsAndItems);

            combatant.client.render.engine.renderer.FeatureTargetRenderer.render(
                    "combatant:iris-hand-mask", dispatcher, handSubmits,
                    handMask.getColorTextureView(), handMask.getDepthTextureView(),
                    combatant.client.render.engine.renderer.FeatureTargetRenderer.Selection.ALL);
        } finally {
            modelView.popMatrix();
            handMatrices.popPose();
            endStandaloneHandFrame();
        }
    }

    private boolean shouldRenderHand() {
        if (VisualPreviewRuntime.isRenderingSubject()) return true;
        Freecam fc = Modules.get(Freecam.class);
        return fc == null || !fc.isEnabled() || fc.renderHand();
    }

    private boolean isActiveForHandRender() {
        return WorldRequiredVisualPreview.available()
                && (isEnabled() || VisualPreviewRuntime.isPreviewingModule("chams"));
    }

    private boolean isFirstPersonHandContext() {
        return VisualPreviewRuntime.isRenderingSubject() || mc.options.getCameraType().isFirstPerson();
    }

    public void compositePreparedHandScene(float tickDelta) {
        PostProcessManager.renderSelected(PostProcessPass.Phase.POST_HAND, tickDelta,
                pass -> pass == handsPass || pass == ghostingPass);
    }

    private void markHandMaskReady() {
        maskReady = true;
        if (ghosting.get()) {
            ghostMaskReady = true;
        } else {
            ghostMaskReady = false;
            // A later toggle must never resurrect an old trail. Clear lazily on the next ghost pass.
            ghostHistoryNeedsClear = true;
            ghostComputeNeedsReset = true;
            chamsCompute.invalidateGhostHistory();
        }
    }

    private void ensureBuffers() {
        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();
        if (w <= 0 || h <= 0) return;

        if (handMask == null) {
            handMask = new TextureTarget("combatant-hand-mask", w, h, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
            bufferW = w;
            bufferH = h;
        } else if (w != bufferW || h != bufferH) {
            handMask.resize(w, h);
            bufferW = w;
            bufferH = h;
        }
    }

    private boolean ensureGhostBuffers() {
        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();
        if (w <= 0 || h <= 0) return false;

        // Quality controls both temporal-buffer resolution and shader sample count. Keeping the
        // history independent from the full-resolution hand mask makes the expensive temporal
        // stages scale predictably without changing the actual hand render resolution.
        float historyScale = ghostHistoryScale();
        int historyW = Math.max(1, Math.round(w * historyScale));
        int historyH = Math.max(1, Math.round(h * historyScale));

        if (ghostHistoryRead == null || ghostHistoryWrite == null) {
            ghostHistoryRead = new TextureTarget("combatant-hand-ghost-history-a", historyW, historyH, GpuFormat.RGBA8_UNORM, null);
            ghostHistoryWrite = new TextureTarget("combatant-hand-ghost-history-b", historyW, historyH, GpuFormat.RGBA8_UNORM, null);
            ghostBufferW = historyW;
            ghostBufferH = historyH;
            ghostHistoryNeedsClear = true;
        } else if (historyW != ghostBufferW || historyH != ghostBufferH) {
            ghostHistoryRead.resize(historyW, historyH);
            ghostHistoryWrite.resize(historyW, historyH);
            ghostBufferW = historyW;
            ghostBufferH = historyH;
            ghostHistoryNeedsClear = true;
        }

        if (ghostHistoryNeedsClear) {
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            if (ghostHistoryRead.getColorTexture() != null) {
                encoder.clearColorTexture(ghostHistoryRead.getColorTexture(), new org.joml.Vector4f(0.0f, 0.0f, 0.0f, 0.0f));
            }
            if (ghostHistoryWrite.getColorTexture() != null) {
                encoder.clearColorTexture(ghostHistoryWrite.getColorTexture(), new org.joml.Vector4f(0.0f, 0.0f, 0.0f, 0.0f));
            }
            ghostHistoryNeedsClear = false;
        }

        return ghostHistoryRead.getColorTextureView() != null && ghostHistoryWrite.getColorTextureView() != null;
    }

    private boolean ensureMetallicOccupancyBuffers() {
        int framebufferW = mc.getWindow().getWidth();
        int framebufferH = mc.getWindow().getHeight();
        if (framebufferW <= 0 || framebufferH <= 0) return false;

        int occupancyW = Math.max(1, (framebufferW + METALLIC_OCCUPANCY_CELL_SIZE - 1) / METALLIC_OCCUPANCY_CELL_SIZE);
        int occupancyH = Math.max(1, (framebufferH + METALLIC_OCCUPANCY_CELL_SIZE - 1) / METALLIC_OCCUPANCY_CELL_SIZE);
        try {
            if (metallicOccupancyRaw == null || metallicOccupancyDilated == null) {
                closeMetallicOccupancyBuffers();
                metallicOccupancyRaw = new TextureTarget(
                        "combatant-hand-metallic-occupancy-raw", occupancyW, occupancyH, GpuFormat.RGBA8_UNORM, null);
                metallicOccupancyDilated = new TextureTarget(
                        "combatant-hand-metallic-occupancy-dilated", occupancyW, occupancyH, GpuFormat.RGBA8_UNORM, null);
                metallicOccupancyW = occupancyW;
                metallicOccupancyH = occupancyH;
            } else if (occupancyW != metallicOccupancyW || occupancyH != metallicOccupancyH) {
                metallicOccupancyRaw.resize(occupancyW, occupancyH);
                metallicOccupancyDilated.resize(occupancyW, occupancyH);
                metallicOccupancyW = occupancyW;
                metallicOccupancyH = occupancyH;
            }
            return metallicOccupancyRaw.getColorTextureView() != null
                    && metallicOccupancyDilated.getColorTextureView() != null;
        } catch (Throwable ignored) {
            closeMetallicOccupancyBuffers();
            return false;
        }
    }

    private void closeMetallicOccupancyBuffers() {
        if (metallicOccupancyRaw != null) {
            metallicOccupancyRaw.destroyBuffers();
            metallicOccupancyRaw = null;
        }
        if (metallicOccupancyDilated != null) {
            metallicOccupancyDilated.destroyBuffers();
            metallicOccupancyDilated = null;
        }
        metallicOccupancyW = -1;
        metallicOccupancyH = -1;
    }

    private void swapGhostHistory() {
        TextureTarget tmp = ghostHistoryRead;
        ghostHistoryRead = ghostHistoryWrite;
        ghostHistoryWrite = tmp;
    }

    private GpuSampler getHandMaskSampler() {
        if (handMaskSampler == null) {
            handMaskSampler = RenderSystem.getSamplerCache().getSampler(
                    AddressMode.CLAMP_TO_EDGE,
                    AddressMode.CLAMP_TO_EDGE,
                    FilterMode.NEAREST,
                    FilterMode.NEAREST,
                    false
            );
        }
        return handMaskSampler;
    }

    /** Smooth silhouette coverage for Metallic/Smoke, without blurring occupancy-cell lookups. */
    private GpuSampler getHandMaterialMaskSampler() {
        return RenderSystem.getSamplerCache().getSampler(
                AddressMode.CLAMP_TO_EDGE,
                AddressMode.CLAMP_TO_EDGE,
                FilterMode.LINEAR,
                FilterMode.LINEAR,
                false
        );
    }

    private boolean isSmokeMode() {
        return "Smoke".equals(mode.get());
    }

    private boolean isMetallicMode() {
        return "Metallic".equals(mode.get());
    }

    private boolean isRiftMode() {
        return "Rift".equals(mode.get());
    }

    private boolean isEdgeMaterialMode() {
        return isSmokeMode() || isMetallicMode();
    }

    private boolean hasColorFill() {
        return hasSurfaceEffects() || isGlassMode() || isProjectionMode();
    }

    private boolean isClearGlassMode() {
        return "ClearGlass".equals(mode.get());
    }

    private boolean isGlowOutlineMode() { return "GlowOutline".equals(mode.get()); }
    private boolean isFlameMode() { return "Flame".equals(mode.get()); }
    private boolean isHologramMode() { return "Hologram".equals(mode.get()); }
    private boolean isProjectionMode() { return isClearGlassMode() || isGlowOutlineMode() || isFlameMode() || isHologramMode(); }
    private boolean hasOutlineEffect() { return isGlowOutlineMode() && outlineEffects.get(OPTION_GLOW); }
    private boolean hasOutlineGlow() { return hasOutlineEffect() && !"Outline".equals(outlineMode.get()); }
    private boolean hasFlameEffect() { return isFlameMode() && flameEffects.get(OPTION_FLAME); }
    private boolean usesProjectionGlass() { return isClearGlassMode() || (isGlowOutlineMode() && outlineEffects.get(OPTION_GLASS))
            || (isFlameMode() && flameEffects.get(OPTION_GLASS)); }

    private boolean hasSurfaceEffects() {
        return isHandEffectMode();
    }

    private boolean isHandEffectMode() {
        return isEdgeMaterialMode() || isRiftMode();
    }

    private boolean isGlowVisible() {
        return hasSurfaceEffects() && glow.get();
    }

    private boolean isShadowVisible() {
        return hasSurfaceEffects() && shadow.get();
    }

    private boolean isCustomEffectColor() {
        return hasSurfaceEffects() && "Custom".equals(effectColorSource.get());
    }

    private boolean isCustomMetallicVisualColor() {
        return isMetallicMode() && "Custom".equals(visualColorSource.get());
    }

    public boolean isGlassMode() {
        return "Glass".equals(mode.get());
    }

    private boolean isGhostingVisible() {
        return hands.get() && ghosting.get();
    }

    private int ghostQualityLevel() {
        return switch (ghostingQuality.get()) {
            case "Performance" -> 1;
            case "High" -> 3;
            case "Ultra" -> 4;
            default -> 2;
        };
    }

    private float ghostHistoryScale() {
        return switch (ghostQualityLevel()) {
            case 1 -> 0.35f;
            case 3 -> 0.75f;
            case 4 -> 1.0f;
            default -> 0.50f;
        };
    }

    private int materialFillRgb() {
        int fill = fillColor.getArgb();
        if ("Theme".equals(visualColorSource.get())) {
            Themes.Theme theme = Theme.theme();
            return forceOpaque(mixRgb(theme.accent(), theme.textPrimary(), 0.18f));
        }
        return forceOpaque(fill);
    }

    private int metallicBaseRgb() {
        if ("Theme".equals(visualColorSource.get())) {
            Themes.Theme theme = Theme.theme();
            return forceOpaque(mixRgb(theme.surfaceHover(), theme.accent(), 0.42f));
        }
        return forceOpaque(metallicBase.getArgb());
    }

    private int metallicHighlightRgb() {
        if ("Theme".equals(visualColorSource.get())) {
            Themes.Theme theme = Theme.theme();
            return forceOpaque(mixRgb(theme.textPrimary(), theme.accentSoft(), 0.28f));
        }
        return forceOpaque(metallicHighlight.getArgb());
    }

    private int glowRgb(int materialRgb) {
        String source = effectColorSource.get();
        if ("Custom".equals(source)) return forceOpaque(glowColor.getArgb());
        if ("Theme".equals(source)) return forceOpaque(Theme.theme().accentSoft());
        return forceOpaque(mixRgb(materialRgb, 0xFFFFFFFF, 0.25f));
    }

    private int shadowRgb(int materialRgb) {
        String source = effectColorSource.get();
        if ("Custom".equals(source)) return forceOpaque(shadowColor.getArgb());
        if ("Theme".equals(source))
            return forceOpaque(mixRgb(Theme.theme().windowBg(), Theme.theme().accent(), 0.08f));
        return forceOpaque(mixRgb(materialRgb, 0xFF05070C, 0.72f));
    }

    public void captureClearGlassScene() {
        clearGlassScene = null;
        if (!(usesProjectionGlass() || isHologramMode()) || !isActiveForHandRender() || mc.player == null || mc.level == null
                || !hands.get() || !shouldRenderHand() || !isFirstPersonHandContext()) return;
        var main = mc.gameRenderer.mainRenderTarget();
        var source = main.getColorTextureView();
        if (source == null || main.width <= 0 || main.height <= 0) return;
        var format = source.texture().getFormat();
        if (format != GpuFormat.RGBA8_UNORM && format != GpuFormat.RGBA16_FLOAT) return;
        var resources = CombatantRenderSystem.resources();
        try {
            var snapshot = resources.frameTransient(new TransientTargetDescriptor("chams-clear-glass-scene",
                    main.width, main.height, false, format, 1, TransientTargetDescriptor.Lifetime.FRAME, "Chams"));
            if (source.texture() instanceof IMsaaTexture msaa && msaa.combatant$isMsaa()) {
                if (!CombatantRenderSystem.rhi().msaa().resolve(main, snapshot, true, false)) return;
            } else {
                PostProcessManager.copy(source, snapshot.getColorTextureView());
            }
            clearGlassScene = snapshot.getColorTextureView();
            clearGlassSceneFrame = resources.frameId();
        } catch (RuntimeException | LinkageError failure) {
            combatant.client.util.logging.DebugLog.warnOnce("chams.clear_glass.capture", "Clear Glass scene capture failed: %s", failure.toString());
        }
    }

    private boolean renderHandProjection(GpuTextureView src, GpuTextureView dst, GpuTextureView maskView, float time) {
        var scene = clearGlassSceneFrame == CombatantRenderSystem.resources().frameId() ? clearGlassScene : null;
        clearGlassScene = null;
        HandPalette colors = isGlowOutlineMode() && "Theme".equals(outlineColorSource.get())
                ? handPalette(AnimatedRenderColors.Mode.THEME, fillColorSpeed.get(), 0xFFFFFFFF, 0xFFFFFFFF, 1.0f, 90.0f)
                : materialPalette(forceOpaque(materialFillRgb()));
        HandProjectionRenderer.Palette palette = new HandProjectionRenderer.Palette(colors.primary(), colors.secondary(),
                colors.mode(), colors.speed(), colors.span(), colors.angle());
        HandPalette glassColors = "Theme".equals(clearGlassTintSource.get())
                ? handPalette(AnimatedRenderColors.Mode.THEME, fillColorSpeed.get(), 0xFFFFFFFF, 0xFFFFFFFF, 1.0f, 90.0f) : materialPalette(forceOpaque(materialFillRgb()));
        HandProjectionRenderer.Palette glassPalette = new HandProjectionRenderer.Palette(glassColors.primary(), glassColors.secondary(),
                glassColors.mode(), glassColors.speed(), glassColors.span(), glassColors.angle());
        HandProjectionRenderer.Glass glass = usesProjectionGlass() ? new HandProjectionRenderer.Glass(
                clearGlassSaturation.get(), clearGlassBrightness.get(), clearGlassDistortion.get() * 0.01f,
                clearGlassTint.get(), clearGlassBlur.get() / 8.0f) : null;
        HandProjectionRenderer.Outline outline = hasOutlineEffect() ? new HandProjectionRenderer.Outline(
                outlineRadius.get(), hasOutlineGlow() ? outlineStrength.get() : 0.0f,
                "Glow".equals(outlineMode.get()) ? 0.0f : outlineWidth.get(), outlineEffects.get(OPTION_ADDITIVE)) : null;
        ItemStack main = mc.player.getMainHandItem(), off = mc.player.getOffhandItem();
        boolean leftHanded = mc.player.getMainArm() == HumanoidArm.LEFT;
        HandProjectionRenderer.Flame flame = hasFlameEffect() ? new HandProjectionRenderer.Flame(
                flameStrength.get(), flameRise.get(), flameWobble.get(), flameLength.get(), flameBrightness.get(),
                "Rarity".equals(flameColorSource.get()), flameEffects.get(OPTION_ITEMS_ONLY),
                handItemColor(leftHanded ? main : off), handItemColor(leftHanded ? off : main)) : null;
        HandProjectionRenderer.Hologram hologram = isHologramMode() ? new HandProjectionRenderer.Hologram(
                hologramOpacity.get(), hologramTransparency.get(), hologramScanlines.get(), hologramScanSpeed.get(),
                hologramGlitch.get(), hologramFlicker.get()) : null;
        return handProjection.render(src, dst, maskView, scene, palette, glassPalette, glass, outline, flame, hologram, time,
                TickDelta.frameDeltaSeconds(), mc.level, VisualPreviewRuntime.isRenderingSubject());
    }

    private static float[] handItemColor(ItemStack stack) {
        float[] color = RarityColorUtil.INSTANCE.getRarityColor(stack);
        color[3] = stack.isEmpty() ? 0.0f : 1.0f;
        return color;
    }

    private boolean renderHands(GpuTextureView src, GpuTextureView dst, float tickDelta) {
        if (!maskReady) return false;
        if (handMask == null) {
            maskReady = false;
            return false;
        }

        var maskView = handMask.getColorTextureView();
        if (maskView == null) {
            maskReady = false;
            return false;
        }

        float rawTime = getRawTime();

        if (isProjectionMode()) {
            maskReady = false;
            return renderHandProjection(src, dst, maskView, rawTime);
        }
        handProjection.close();

        if ("Glass".equals(mode.get())) {
            int fillArgb = fillColor.getArgb();

            HandPalette palette = materialPalette(fillArgb);
            float fillR = channel(palette.primary(), 16);
            float fillG = channel(palette.primary(), 8);
            float fillB = channel(palette.primary(), 0);
            float fillA = channel(fillArgb, 24);

            int w = mc.getWindow().getWidth();
            int h = mc.getWindow().getHeight();
            float glassAlpha = clamp01(fillA);
            float glassStrength = Math.max(0.0f, fillA * 4.0f);
            float glassLevel = Math.min(glassStrength, 4.0f);

            float edgeWidth = 12.0f + glassLevel * 2.25f;
            float refractionPx = 5.5f + glassLevel * 2.35f;
            float hazeStrength = 0.72f + Math.min(glassStrength, 3.0f) * 0.085f;
            float frostBlurPx = 5.0f + glassLevel * 1.65f;
            float bodyFrost = 0.48f + Math.min(glassStrength, 3.0f) * 0.105f;
            float chromaticPx = 1.65f + glassLevel * 0.42f;
            float edgeRefractionMul = 1.15f + glassLevel * 0.11f;
            float clarity = 0.08f;

            HandGlassUniforms.update(
                    w, h, rawTime, edgeWidth,
                    fillR, fillG, fillB, glassAlpha,
                    glassStrength, refractionPx, hazeStrength, frostBlurPx,
                    bodyFrost, chromaticPx, edgeRefractionMul, clarity,
                    channel(palette.secondary(), 16), channel(palette.secondary(), 8),
                    channel(palette.secondary(), 0), channel(palette.secondary(), 24),
                    palette.mode(), palette.speed(), palette.span(), palette.angle()
            );

            FullScreenRenderer.begin("Combatant Hand Glass")
                    .attachment(dst)
                    .pipeline(HandEffectPipelines.HAND_GLASS)
                    .uniform("HandGlass", HandGlassUniforms.get())
                    .sampler("u_Src", src, PostProcessManager.getSampler())
                    .sampler("u_Mask", maskView, getHandMaskSampler())
                    .end();
        } else if ("Metallic".equals(mode.get())) {
            int fillArgb = fillColor.getArgb();
            int baseRgb = metallicBaseRgb();
            int hiRgb = metallicHighlightRgb();
            HandPalette palette = materialPalette(AnimatedRenderColors.withAlpha(baseRgb, (fillArgb >>> 24) & 0xFF));
            baseRgb = palette.primary();
            int glowRgb = glowRgb(baseRgb);
            int shadowRgb = shadowRgb(baseRgb);

            float fillA = channel(fillArgb, 24);
            float glowA = glow.get() ? glowAlpha.get() : 0.0f;
            float shadowA = shadow.get() ? shadowAlpha.get() : 0.0f;
            GpuTextureView occupancyView = chamsCompute.buildMetallicOccupancy(
                    CombatantRenderSystem.rhi(),
                    maskView,
                    getHandMaskSampler(),
                    mc.getWindow().getWidth(),
                    mc.getWindow().getHeight(),
                    edgeWidth.get(),
                    METALLIC_OCCUPANCY_CELL_SIZE
            );
            boolean computeOccupancyReady = occupancyView != null;
            boolean occupancyReady = computeOccupancyReady || ensureMetallicOccupancyBuffers();

            HandMetallicUniforms.update(
                    channel(baseRgb, 16), channel(baseRgb, 8), channel(baseRgb, 0), fillA,
                    channel(hiRgb, 16), channel(hiRgb, 8), channel(hiRgb, 0), 1.0f,
                    channel(glowRgb, 16), channel(glowRgb, 8), channel(glowRgb, 0), glowA,
                    channel(shadowRgb, 16), channel(shadowRgb, 8), channel(shadowRgb, 0), shadowA,
                    metallicIntensity.get(), metallicSharpness.get(), metallicEdge.get(), rawTime,
                    metallicSweepSpeed.get(), metallicSweepScale.get(), metallicBrushedLines.get(), metallicFlakes.get(),
                    glowStrength.get(), shadowStrength.get(), edgeWidth.get(), metallicPrism.get(),
                    occupancyReady,
                    channel(palette.secondary(), 16), channel(palette.secondary(), 8),
                    channel(palette.secondary(), 0), channel(palette.secondary(), 24),
                    palette.mode(), palette.speed(), palette.span(), palette.angle()
            );

            if (!computeOccupancyReady) {
                occupancyView = maskView;
                if (occupancyReady) {
                    FullScreenRenderer.begin("Combatant Hand Metallic Occupancy")
                            .attachment(metallicOccupancyRaw)
                            .pipeline(HandEffectPipelines.HAND_MASK_OCCUPANCY)
                            .sampler("u_Mask", maskView, getHandMaskSampler())
                            .end();
                    FullScreenRenderer.begin("Combatant Hand Metallic Occupancy Dilate")
                            .attachment(metallicOccupancyDilated)
                            .pipeline(HandEffectPipelines.HAND_MASK_OCCUPANCY_DILATE)
                            .uniform("HandMetallic", HandMetallicUniforms.get())
                            .sampler("u_Mask", metallicOccupancyRaw.getColorTextureView(), getHandMaskSampler())
                            .end();
                    occupancyView = metallicOccupancyDilated.getColorTextureView();
                }
            }
            FullScreenRenderer.begin("Combatant Hand Metallic")
                    .attachment(dst)
                    .pipeline(HandEffectPipelines.HAND_METALLIC)
                    .uniform("HandMetallic", HandMetallicUniforms.get())
                    .sampler("u_Src", src, PostProcessManager.getSampler())
                    .sampler("u_Mask", maskView, getHandMaterialMaskSampler())
                    .sampler("u_Occupancy", occupancyView, getHandMaskSampler())
                    .end();
        } else if ("Rift".equals(mode.get())) {
            int fillArgb = fillColor.getArgb();
            int fillRgb = materialFillRgb();
            HandPalette palette = materialPalette(AnimatedRenderColors.withAlpha(fillRgb, (fillArgb >>> 24) & 0xFF));
            fillRgb = palette.primary();
            int causticRgb = glowRgb(fillRgb);
            int shadowRgb = shadowRgb(fillRgb);

            float fillA = channel(fillArgb, 24);
            float causticA = glow.get() ? glowAlpha.get() : 0.0f;
            float shadowA = shadow.get() ? shadowAlpha.get() : 0.0f;
            int w = mc.getWindow().getWidth();
            int h = mc.getWindow().getHeight();

            HandRiftUniforms.update(
                    channel(fillRgb, 16), channel(fillRgb, 8), channel(fillRgb, 0), fillA,
                    channel(causticRgb, 16), channel(causticRgb, 8), channel(causticRgb, 0), causticA,
                    channel(shadowRgb, 16), channel(shadowRgb, 8), channel(shadowRgb, 0), shadowA,
                    w, h, rawTime, riftFieldWidth.get(),
                    riftDistortion.get(), riftFlowSpeed.get(), riftCaustics.get(), quality.get(),
                    glowStrength.get(), shadowStrength.get(), 0.0f, 0.0f,
                    channel(palette.secondary(), 16), channel(palette.secondary(), 8),
                    channel(palette.secondary(), 0), channel(palette.secondary(), 24),
                    palette.mode(), palette.speed(), palette.span(), palette.angle()
            );

            FullScreenRenderer.begin("Combatant Hand Rift")
                    .attachment(dst)
                    .pipeline(HandEffectPipelines.HAND_RIFT)
                    .uniform("HandRift", HandRiftUniforms.get())
                    .sampler("u_Src", src, PostProcessManager.getSampler())
                    .sampler("u_Mask", maskView, getHandMaskSampler())
                    .end();
        } else {
            int fillArgb = fillColor.getArgb();
            int fillRgb = materialFillRgb();
            HandPalette palette = materialPalette(AnimatedRenderColors.withAlpha(fillRgb, (fillArgb >>> 24) & 0xFF));
            fillRgb = palette.primary();
            int glowRgb = glowRgb(fillRgb);
            int shadowRgb = shadowRgb(fillRgb);

            float fillA = channel(fillArgb, 24);
            float glowA = glow.get() ? glowAlpha.get() : 0.0f;
            float shadowA = shadow.get() ? shadowAlpha.get() : 0.0f;

            int w = mc.getWindow().getWidth();
            int h = mc.getWindow().getHeight();

            HandSmokeUniforms.update(
                    channel(fillRgb, 16), channel(fillRgb, 8), channel(fillRgb, 0), fillA,
                    channel(glowRgb, 16), channel(glowRgb, 8), channel(glowRgb, 0), glowA,
                    channel(shadowRgb, 16), channel(shadowRgb, 8), channel(shadowRgb, 0), shadowA,
                    edgeWidth.get(), quality.get(), smokeOctaves.get(), rawTime * smokeSpeed.get(),
                    w, h, smokeScale.get(), smokeContrast.get(),
                    smokeSwirl.get(), glowStrength.get(), shadowStrength.get(), smokeDensity.get(),
                    channel(palette.secondary(), 16), channel(palette.secondary(), 8),
                    channel(palette.secondary(), 0), channel(palette.secondary(), 24),
                    palette.mode(), palette.speed(), palette.span(), palette.angle(), rawTime
            );

            FullScreenRenderer.begin("Combatant Hand Smoke")
                    .attachment(dst)
                    .pipeline(HandEffectPipelines.HAND_SMOKE)
                    .uniform("HandSmoke", HandSmokeUniforms.get())
                    .sampler("u_Src", src, PostProcessManager.getSampler())
                    .sampler("u_Mask", maskView, getHandMaterialMaskSampler())
                    .end();
        }

        maskReady = false;
        return true;
    }

    private boolean renderGhosting(PostProcessExecutionContext execution) {
        if (execution == null || execution.source() == null || execution.destination() == null) return false;
        GpuTextureView maskView = readyGhostMask();
        if (maskView == null) return false;

        GhostFrameParams frame = ghostFrameParams();
        if (execution.destinationStorage() != null && chamsCompute.supported(execution.rhi())) {
            boolean computed = chamsCompute.renderGhosting(
                    execution.rhi(),
                    execution.destinationStorage(),
                    execution.source(),
                    maskView,
                    PostProcessManager.getSampler(),
                    mc.getWindow().getWidth(),
                    mc.getWindow().getHeight(),
                    frame.dt(),
                    frame.time(),
                    frame.colorR(),
                    frame.colorG(),
                    frame.colorB(),
                    frame.colorA(),
                    frame.decay(),
                    frame.strength(),
                    frame.blurPx(),
                    0.96f,
                    frame.quality(),
                    frame.octaves(),
                    frame.speed(),
                    frame.scale(),
                    frame.swirl(),
                    frame.contrast(),
                    frame.density(),
                    frame.historyScale(),
                    frame.endR(), frame.endG(), frame.endB(), frame.endA(),
                    frame.paletteMode(), frame.paletteSpeed(), frame.paletteSpan(), frame.paletteAngle(),
                    frame.smoke(), frame.rings(), frame.ringFrequency(), frame.ringSpeed(),
                    ghostComputeNeedsReset
            );
            if (computed) {
                ghostComputeNeedsReset = false;
                // Raster history is a separate fallback chain. Keep it marked stale while compute owns history.
                ghostHistoryNeedsClear = true;
                ghostMaskReady = false;
                return true;
            }
        }

        // A policy/backend change back to compute must never resurrect an old compute trail.
        ghostComputeNeedsReset = true;
        chamsCompute.invalidateGhostHistory();
        return renderGhostingRaster(execution.source(), execution.destination(), maskView, frame);
    }

    private GpuTextureView readyGhostMask() {
        if (!ghostMaskReady || handMask == null || handMask.getColorTextureView() == null) {
            ghostMaskReady = false;
            return null;
        }
        return handMask.getColorTextureView();
    }

    private record HandPalette(int primary, int secondary, float mode, float speed, float span, float angle) { }

    private HandPalette handPalette(AnimatedRenderColors.Mode mode, int speed,
                                    int primary, int secondary, float span, float angle) {
        AnimatedRenderColors.Mode resolved = mode != null ? mode : AnimatedRenderColors.Mode.STATIC;
        if (resolved == AnimatedRenderColors.Mode.THEME) {
            Themes.GradientSpec gradient = Themes.hudForegroundGradient();
            int opacity = (primary >>> 24) & 0xFF;
            return new HandPalette(
                    AnimatedRenderColors.withAlpha(gradient.start(), opacity),
                    AnimatedRenderColors.withAlpha(gradient.end(), opacity),
                    AnimatedRenderColors.shaderMode(resolved), 1.0f / (0.36f * Math.max(1, speed)),
                    1.0f, gradient.angleDeg());
        }
        int end = AnimatedRenderColors.angularSecondaryColor(resolved, primary, secondary);
        return new HandPalette(primary, end, AnimatedRenderColors.shaderMode(resolved),
                1.0f / (0.36f * Math.max(1, speed)), span, angle);
    }

    private HandPalette materialPalette(int primaryColor) {
        return handPalette(fillColorMode.get(), fillColorSpeed.get(), primaryColor, fillColor2.getArgb(),
                fillGradientSpan.get(), fillGradientAngle.get());
    }

    private GhostFrameParams ghostFrameParams() {
        float dt = TickDelta.frameDeltaSeconds();
        if (!Float.isFinite(dt) || dt <= 0.0f) dt = 1.0f / 60.0f;
        dt = Math.min(dt, 0.10f);

        float duration = Math.max(0.01f, ghostingDuration.get());
        float decay = (float) Math.pow(0.02, dt / duration);
        HandPalette palette = handPalette(ghostingColorMode.get(), ghostingColorSpeed.get(),
                ghostingColor.getArgb(), ghostingColor2.getArgb(),
                ghostingGradientSpan.get(), ghostingGradientAngle.get());
        int ghostArgb = palette.primary();
        return new GhostFrameParams(
                dt, getRawTime(),
                channel(ghostArgb, 16), channel(ghostArgb, 8), channel(ghostArgb, 0), channel(ghostArgb, 24),
                decay, ghostingStrength.get(), ghostingBlur.get(),
                ghostQualityLevel(), ghostingOctaves.get(), ghostingSpeed.get(), ghostingScale.get(),
                ghostingSwirl.get(), ghostingContrast.get(), ghostingDensity.get(), ghostHistoryScale(),
                channel(palette.secondary(), 16), channel(palette.secondary(), 8),
                channel(palette.secondary(), 0), channel(palette.secondary(), 24),
                palette.mode(), palette.speed(), palette.span(), palette.angle(),
                ghostingSmoke.get(), ghostingRings.get(), ghostingRingFrequency.get(), ghostingRingSpeed.get()
        );
    }

    private boolean renderGhostingRaster(GpuTextureView src,
                                         GpuTextureView dst,
                                         GpuTextureView maskView,
                                         GhostFrameParams frame) {
        if (!ensureGhostBuffers()) {
            ghostMaskReady = false;
            return false;
        }

        GpuTextureView historyView = ghostHistoryRead.getColorTextureView();
        GpuTextureView nextHistoryView = ghostHistoryWrite.getColorTextureView();
        if (historyView == null || nextHistoryView == null) {
            ghostMaskReady = false;
            return false;
        }

        HandGhostingUniforms.update(
                mc.getWindow().getWidth(),
                mc.getWindow().getHeight(),
                frame.dt(),
                frame.time(),
                frame.colorR(), frame.colorG(), frame.colorB(), frame.colorA(),
                frame.decay(),
                frame.strength(),
                frame.blurPx(),
                0.96f,
                frame.quality(),
                frame.octaves(),
                frame.speed(),
                frame.scale(),
                frame.swirl(),
                frame.contrast(),
                frame.density(),
                frame.historyScale(),
                frame.endR(), frame.endG(), frame.endB(), frame.endA(),
                frame.paletteMode(), frame.paletteSpeed(), frame.paletteSpan(), frame.paletteAngle(),
                frame.smoke(), frame.rings(), frame.ringFrequency(), frame.ringSpeed()
        );

        FullScreenRenderer.begin("Combatant Hand Ghost History")
                .attachment(nextHistoryView)
                .pipeline(HandEffectPipelines.HAND_GHOSTING_HISTORY)
                .uniform("HandGhosting", HandGhostingUniforms.get())
                .sampler("u_History", historyView, PostProcessManager.getSampler())
                .sampler("u_Mask", maskView, PostProcessManager.getSampler())
                .end();

        FullScreenRenderer.begin("Combatant Hand Ghost Composite")
                .attachment(dst)
                .pipeline(HandEffectPipelines.HAND_GHOSTING)
                .uniform("HandGhosting", HandGhostingUniforms.get())
                .sampler("u_Src", src, PostProcessManager.getSampler())
                .sampler("u_History", nextHistoryView, PostProcessManager.getSampler())
                .end();

        swapGhostHistory();
        ghostComputeNeedsReset = true;
        ghostMaskReady = false;
        return true;
    }

    private record GhostFrameParams(
            float dt, float time,
            float colorR, float colorG, float colorB, float colorA,
            float decay, float strength, float blurPx,
            int quality, int octaves, float speed, float scale,
            float swirl, float contrast, float density, float historyScale,
            float endR, float endG, float endB, float endA,
            float paletteMode, float paletteSpeed, float paletteSpan, float paletteAngle,
            float smoke, float rings, float ringFrequency, float ringSpeed
    ) { }

    private float getRawTime() {
        return (float) (Util.getMillis() / 1000.0);
    }

    private final class HandsPass implements PostProcessPass, PostProcessBackendResourceOwner {
        @Override
        public boolean isActive() {
            return isActiveForHandRender()
                    && mc.player != null
                    && mc.level != null
                    && hands.get()
                    && isFirstPersonHandContext();
        }

        @Override
        public Phase getPhase() {
            return Phase.POST_HAND;
        }

        @Override
        public boolean render(PostProcessExecutionContext execution) {
            if (execution == null || execution.context() == null) return false;
            if (!isActiveForHandRender() || mc.player == null || mc.level == null) return false;
            if (!hands.get() || !isFirstPersonHandContext()) return false;
            return Chams.this.renderHands(
                    execution.source(), execution.destination(), execution.context().tickDelta());
        }

        @Override
        public void releaseBackendResources(CombatantRhi owner) {
            clearGlassScene = null;
            handProjection.close();
            chamsCompute.release(owner);
        }
    }

    private final class GhostingPass implements PostProcessPass {
        @Override
        public boolean isActive() {
            return isActiveForHandRender()
                    && mc.player != null
                    && mc.level != null
                    && hands.get()
                    && ghosting.get()
                    && isFirstPersonHandContext();
        }

        @Override
        public int getPriority() {
            // Must run after HandsPass so the trail is composited over Smoke/Metallic/Glass.
            return 20;
        }

        @Override
        public Phase getPhase() {
            return Phase.POST_HAND;
        }

        @Override
        public boolean prefersStorageOutput(CombatantRhi rhi) {
            return chamsCompute.supported(rhi);
        }

        @Override
        public boolean render(PostProcessExecutionContext execution) {
            if (!isActive()) return false;
            return Chams.this.renderGhosting(execution);
        }

    }

}
