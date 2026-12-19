/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import java.util.List;

import combatant.client.render.engine.world.WorldRenderContributions;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.config.values.*;
import combatant.client.features.module.*;
import combatant.client.features.module.Module;
import combatant.client.render.effects.weather.ProceduralRainRenderer;
import combatant.client.render.effects.particle.CanopyFireflies;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.theme.Themes;
import net.fabricmc.loader.api.FabricLoader;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.depth.WorldSceneDepth;
import combatant.client.render.engine.pipeline.postprocess.DepthOfFieldPipelines;
import combatant.client.render.engine.postprocess.PostProcessBackendResourceOwner;
import combatant.client.render.engine.postprocess.PostProcessContext;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessExecutionPolicy;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.postprocess.depthoffield.DepthOfFieldQuality;
import combatant.client.render.engine.postprocess.impl.DepthOfFieldComputeBackend;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.shader.RhiStorageImage;
import combatant.client.render.engine.uniform.impl.DepthOfFieldUniforms;
import combatant.client.render.iris.IrisRuntime;
import combatant.client.render.iris.IrisSceneDepth;
import combatant.client.render.sky.DreamFroxelCloudRenderer;
import combatant.client.render.sky.DreamSkyPalette;
import combatant.client.util.logging.DebugLog;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import org.joml.Matrix4f;

@ModuleInfo(id = "reimaginedvisual", displayName = "ReimaginedVisual", category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.reimaginedvisual.description")
public class ReimaginedVisual extends Module implements PostProcessPass, PostProcessBackendResourceOwner, WorldRenderContributions.Contributor, PostProcessManager.Owner {
    @Override
    public java.util.List<PostProcessPass> postProcessPasses() {
        return java.util.List.of(this, proceduralRainRenderer);
    }


    static {
        combatant.client.render.engine.hdr.HdrScene.registerConsumer("reimagined-sky", () -> {
            ReimaginedVisual visual = Modules.get(ReimaginedVisual.class);
            return visual != null && !IrisRuntime.isModLoaded() && (visual.isShaderSkyboxEnabled() || visual.areDreamCloudsEnabled());
        });
    }

    private static final String SETTING_EFFECTS = "effects";
    private static final BooleanGroupValue.Member EFFECT_SHADER_SKY = BooleanGroupValue.Member.of("shader_sky", true);
    private static final BooleanGroupValue.Member EFFECT_DEPTH_OF_FIELD = BooleanGroupValue.Member.of("depth_of_field", false);
    private static final BooleanGroupValue.Member EFFECT_PROCEDURAL_RAIN = BooleanGroupValue.Member.of("procedural_rain", false);
    private static final String SETTING_RAIN_DENSITY = "procedural_rain_density";
    private static final String SETTING_RAIN_DISTANCE = "procedural_rain_distance";
    private static final String SETTING_DREAM_CLOUDS = "dream_clouds";
    private static final String SETTING_DREAM_CLOUD_HEIGHT = "dream_cloud_height";
    private static final String SETTING_DREAM_CLOUD_THICKNESS = "dream_cloud_thickness";
    private static final String SETTING_DREAM_CLOUD_COVERAGE = "dream_cloud_coverage";
    private static final String SETTING_DREAM_CLOUD_SCALE = "dream_cloud_scale";
    private static final String SETTING_DREAM_CLOUD_DENSITY = "dream_cloud_density";
    private static final String SETTING_DREAM_CLOUD_QUALITY = "dream_cloud_quality";
    private static final String SETTING_DREAM_FAR_CLOUDS = "dream_far_clouds";
    private static final String SETTING_DREAM_CIRRUS = "dream_cirrus";
    private static final String SETTING_DREAM_SKY_PALETTE = "dream_sky_palette";
    private static final String SETTING_DREAM_AURORA = "dream_aurora";
    private static final String SETTING_DREAM_AURORA_INTENSITY = "dream_aurora_intensity";
    private static final String SETTING_DREAM_AURORA_SPEED = "dream_aurora_speed";

    private static final String SETTING_DOF_DEPTH_SOURCE = "dof_depth_source";
    private static final String SETTING_DOF_FAR_START = "dof_far_start";
    private static final String SETTING_DOF_FAR_TRANSITION = "dof_far_transition";
    private static final String SETTING_DOF_STRENGTH = "dof_strength";
    private static final String SETTING_DOF_MAX_RADIUS = "dof_max_radius";
    private static final String SETTING_DOF_QUALITY = "dof_quality";
    private static final String SETTING_DOF_DEBUG_COC = "dof_debug_coc";
    private static final String IRIS_SHADER_SKYBOX_REASON_KEY = "setting.reimaginedvisual.skybox_shader.iris_blocked";
    private static final String IRIS_SHADER_SKYBOX_REASON_FALLBACK = "Iris is loaded; ReimaginedVisual shader skybox is not used.";
    private static final String IRIS_DOF_REASON_KEY = "setting.reimaginedvisual.depth_of_field.iris_blocked";
    private static final String IRIS_DOF_REASON_FALLBACK = "Iris shaderpack pipeline is active.";
    private static final List<BooleanGroupValue.Member> DEFAULT_EFFECTS = createDefaultEffects();
    private final Matrix4f dofProjection = new Matrix4f();
    private TextureTarget dofFocusTarget;
    private final DepthOfFieldComputeBackend dofComputeBackend = new DepthOfFieldComputeBackend();
    @SettingId(SETTING_EFFECTS) private final BooleanGroupValue effects = new BooleanGroupValue("reimaginedVisualEffects", DEFAULT_EFFECTS);
    public enum DreamCloudQuality {
        // Froxels cache illumination, not silhouette detail. The lower-resolution
        // raymarch is reconstructed temporally into the full-size image.
        LOW(24, 4, 24), MEDIUM(20, 3, 28), HIGH(16, 2, 36), ULTRA(12, 2, 48);

        private final int pixelStride;
        private final int integrationStride;
        private final int slices;

        DreamCloudQuality(int pixelStride, int integrationStride, int slices) {
            this.pixelStride = pixelStride;
            this.integrationStride = integrationStride;
            this.slices = slices;
        }

        public int pixelStride() { return pixelStride; }
        public int integrationStride() { return integrationStride; }
        public int slices() { return slices; }
    }

    @SettingId(SETTING_DREAM_CLOUDS) private final BooleanValue dreamClouds = shaderSkyboxNotAppliedWithIris(
            new BooleanValue("reimaginedVisualDreamClouds", true));
    @SettingId(SETTING_DREAM_CLOUD_HEIGHT) private final NumberValue<Float> dreamCloudHeight = shaderSkyboxNotAppliedWithIris(new NumberValue<Float>("reimaginedVisualDreamCloudHeight", 192.0f, -32.0f, 512.0f).visibleWhen(this::areDreamCloudSettingsVisible));
    @SettingId(SETTING_DREAM_CLOUD_THICKNESS) private final NumberValue<Float> dreamCloudThickness = shaderSkyboxNotAppliedWithIris(new NumberValue<Float>("reimaginedVisualDreamCloudThickness", 125.0f, 16.0f, 320.0f).visibleWhen(this::areDreamCloudSettingsVisible));
    @SettingId(SETTING_DREAM_CLOUD_COVERAGE) private final NumberValue<Float> dreamCloudCoverage = shaderSkyboxNotAppliedWithIris(new NumberValue<Float>("reimaginedVisualDreamCloudCoverage", 0.53f, 0.0f, 1.0f).visibleWhen(this::areDreamCloudSettingsVisible));
    @SettingId(SETTING_DREAM_CLOUD_SCALE) private final NumberValue<Float> dreamCloudScale = shaderSkyboxNotAppliedWithIris(new NumberValue<Float>("reimaginedVisualDreamCloudScale", 1.4f, 0.4f, 4.0f).visibleWhen(this::areDreamCloudSettingsVisible));
    @SettingId(SETTING_DREAM_CLOUD_DENSITY) private final NumberValue<Float> dreamCloudDensity = shaderSkyboxNotAppliedWithIris(new NumberValue<Float>("reimaginedVisualDreamCloudDensity", 0.75f, 0.05f, 2.0f).visibleWhen(this::areDreamCloudSettingsVisible));
    @SettingId(SETTING_DREAM_CLOUD_QUALITY) private final EnumValue<DreamCloudQuality> dreamCloudQuality = shaderSkyboxNotAppliedWithIris(new EnumValue<>("reimaginedVisualDreamCloudQuality", DreamCloudQuality.MEDIUM, DreamCloudQuality.values()).visibleWhen(this::areDreamCloudSettingsVisible));
    @SettingId(SETTING_DREAM_FAR_CLOUDS) private final BooleanValue dreamFarClouds = shaderSkyboxNotAppliedWithIris(new BooleanValue("reimaginedVisualDreamFarClouds", true).visibleWhen(this::areDreamCloudSettingsVisible));
    @SettingId(SETTING_DREAM_CIRRUS) private final BooleanValue dreamCirrus = shaderSkyboxNotAppliedWithIris(new BooleanValue("reimaginedVisualDreamCirrus", true).visibleWhen(this::areDreamCloudSettingsVisible));
    public enum SkyboxMode implements EnumValue.AliasProvider {
        DREAMCORE, AURORA, BLACK_HOLE, STARFALL, GRADIENT;

        @Override
        public java.util.List<String> aliases() {
            return this == GRADIENT ? java.util.List.of("custom") : java.util.List.of();
        }
    }
    public enum SkyColorMode { THEME, CUSTOM, RAINBOW }
    public enum FireflyColorMode { THEME, CUSTOM }

    @SettingId("skybox_mode") private final EnumValue<SkyboxMode> skyboxMode = shaderSkyboxNotAppliedWithIris(new EnumValue<>("skybox_mode", SkyboxMode.DREAMCORE, SkyboxMode.values()).visibleWhen(this::isShaderSkyboxSettingsVisible));
    @SettingId("ambience_sky_color_mode") private final EnumValue<SkyColorMode> ambienceSkyColorMode = shaderSkyboxNotAppliedWithIris(new EnumValue<>("ambience_sky_color_mode", SkyColorMode.THEME, SkyColorMode.values()).visibleWhen(this::isAlternateSkyVisible));
    @SettingId("ambience_sky_second_color") private final BooleanValue ambienceSkySecondColor = shaderSkyboxNotAppliedWithIris(new BooleanValue("ambience_sky_second_color", true).visibleWhen(() -> isAlternateSkyVisible() && ambienceSkyColorMode.get() != SkyColorMode.RAINBOW));
    @SettingId("ambience_sky_color") private final RGBColorValue ambienceSkyColor = shaderSkyboxNotAppliedWithIris(new RGBColorValue("ambience_sky_color", "#62DCC5").visibleWhen(this::isAlternateCustomColorVisible));
    @SettingId("ambience_sky_color2") private final RGBColorValue ambienceSkyColor2 = shaderSkyboxNotAppliedWithIris(new RGBColorValue("ambience_sky_color2", "#9379EA").visibleWhen(() -> isAlternateCustomColorVisible() && ambienceSkySecondColor.get()));
    @SettingId("ambience_sky_brightness") private final NumberValue<Float> ambienceSkyBrightness = shaderSkyboxNotAppliedWithIris(new NumberValue<Float>("ambience_sky_brightness", 1f, .1f, 2f).visibleWhen(this::isAlternateSkyVisible));

    private boolean isDreamcoreSkyVisible() {
        return isShaderSkyboxSettingsVisible() && skyboxMode.get() == SkyboxMode.DREAMCORE;
    }
    private boolean isAlternateSkyVisible() {
        return isShaderSkyboxSettingsVisible() && skyboxMode.get() != SkyboxMode.DREAMCORE;
    }
    private boolean isAlternateCustomColorVisible() {
        return isAlternateSkyVisible() && ambienceSkyColorMode.get() == SkyColorMode.CUSTOM;
    }
    private boolean isDreamPaletteVisible() {
        return isDreamcoreSkyVisible() || dreamClouds.get();
    }
    public SkyboxMode skyboxMode() { return skyboxMode.get(); }
    public float ambienceSkyBrightness() { return ambienceSkyBrightness.get(); }
    public int ambienceSkyTintMode() {
        return ambienceSkyColorMode.get() == SkyColorMode.RAINBOW ? 2 : ambienceSkySecondColor.get() ? 1 : 0;
    }
    public int ambienceSkyPrimary() {
        return ambienceSkyColorMode.get() == SkyColorMode.CUSTOM ? ambienceSkyColor.getArgb() : Themes.hudAccentGradient().start();
    }
    public int ambienceSkySecondary() {
        return ambienceSkyColorMode.get() == SkyColorMode.CUSTOM ? ambienceSkyColor2.getArgb() : Themes.hudAccentGradient().end();
    }

    public enum SkyPaletteMode { THEME, WORLD_TWEAKS, CUSTOM }

    @SettingId(SETTING_DREAM_SKY_PALETTE) private final EnumValue<SkyPaletteMode> dreamSkyPaletteMode = shaderSkyboxNotAppliedWithIris(new EnumValue<>("reimaginedVisualDreamSkyPalette", SkyPaletteMode.WORLD_TWEAKS, SkyPaletteMode.values()).visibleWhen(this::isDreamPaletteVisible));
    private boolean areCustomSkyColorsVisible() {
        return isDreamPaletteVisible() && dreamSkyPaletteMode.get() == SkyPaletteMode.CUSTOM;
    }
    @SettingId("dream_day_zenith") private final RGBColorValue dreamDayZenith = shaderSkyboxNotAppliedWithIris(new RGBColorValue("reimaginedDreamDayZenith", "#558ECC").visibleWhen(() -> areCustomSkyColorsVisible() && isDreamcoreSkyVisible()));
    @SettingId("dream_day_horizon") private final RGBColorValue dreamDayHorizon = shaderSkyboxNotAppliedWithIris(new RGBColorValue("reimaginedDreamDayHorizon", "#B5C9E3").visibleWhen(() -> areCustomSkyColorsVisible() && isDreamcoreSkyVisible()));
    @SettingId("dream_night_zenith") private final RGBColorValue dreamNightZenith = shaderSkyboxNotAppliedWithIris(new RGBColorValue("reimaginedDreamNightZenith", "#07122B").visibleWhen(() -> areCustomSkyColorsVisible() && isDreamcoreSkyVisible()));
    @SettingId("dream_night_horizon") private final RGBColorValue dreamNightHorizon = shaderSkyboxNotAppliedWithIris(new RGBColorValue("reimaginedDreamNightHorizon", "#302E58").visibleWhen(() -> areCustomSkyColorsVisible() && isDreamcoreSkyVisible()));
    @SettingId("dream_sky_glow") private final RGBColorValue dreamSkyGlow = shaderSkyboxNotAppliedWithIris(new RGBColorValue("reimaginedDreamSkyGlow", "#F4A9B7").visibleWhen(() -> areCustomSkyColorsVisible() && isDreamcoreSkyVisible()));
    @SettingId("dream_stars") private final RGBColorValue dreamStars = shaderSkyboxNotAppliedWithIris(new RGBColorValue("reimaginedDreamStars", "#E4EEFF").visibleWhen(() -> areCustomSkyColorsVisible() && isDreamcoreSkyVisible()));
    @SettingId("dream_cloud_light") private final RGBColorValue dreamCloudLight = shaderSkyboxNotAppliedWithIris(new RGBColorValue("reimaginedDreamCloudLight", "#F4F7FF").visibleWhen(() -> areCustomSkyColorsVisible() && dreamClouds.get()));
    @SettingId("dream_cloud_shadow") private final RGBColorValue dreamCloudShadow = shaderSkyboxNotAppliedWithIris(new RGBColorValue("reimaginedDreamCloudShadow", "#8295CC").visibleWhen(() -> areCustomSkyColorsVisible() && dreamClouds.get()));
    @SettingId("dream_aurora_primary") private final RGBColorValue dreamAuroraPrimary = shaderSkyboxNotAppliedWithIris(new RGBColorValue("reimaginedDreamAuroraPrimary", "#6BEBD2").visibleWhen(() -> areCustomSkyColorsVisible() && isDreamcoreSkyVisible()));
    @SettingId("dream_aurora_secondary") private final RGBColorValue dreamAuroraSecondary = shaderSkyboxNotAppliedWithIris(new RGBColorValue("reimaginedDreamAuroraSecondary", "#9B7CFF").visibleWhen(() -> areCustomSkyColorsVisible() && isDreamcoreSkyVisible()));
    @SettingId(SETTING_DREAM_AURORA) private final BooleanValue dreamAurora = shaderSkyboxNotAppliedWithIris(new BooleanValue("reimaginedDreamAurora", true).visibleWhen(this::isDreamcoreSkyVisible));
    @SettingId(SETTING_DREAM_AURORA_INTENSITY) private final NumberValue<Float> dreamAuroraIntensity = shaderSkyboxNotAppliedWithIris(new NumberValue<Float>("reimaginedDreamAuroraIntensity", .55f, 0f, 2f).visibleWhen(() -> isDreamcoreSkyVisible() && dreamAurora.get()));
    @SettingId(SETTING_DREAM_AURORA_SPEED) private final NumberValue<Float> dreamAuroraSpeed = shaderSkyboxNotAppliedWithIris(new NumberValue<Float>("reimaginedDreamAuroraSpeed", 1f, .05f, 3f).visibleWhen(() -> isDreamcoreSkyVisible() && dreamAurora.get()));

    public DreamSkyPalette dreamSkyPalette() {
        if (dreamSkyPaletteMode.get() == SkyPaletteMode.THEME) return DreamSkyPalette.fromTheme();
        if (dreamSkyPaletteMode.get() == SkyPaletteMode.WORLD_TWEAKS)
            return DreamSkyPalette.fromWorldTweaks(Modules.get(WorldTweaks.class));
        return new DreamSkyPalette(dreamDayZenith.getArgb(), dreamDayHorizon.getArgb(),
                dreamNightZenith.getArgb(), dreamNightHorizon.getArgb(), dreamSkyGlow.getArgb(),
                dreamStars.getArgb(), dreamCloudLight.getArgb(), dreamCloudShadow.getArgb(),
                dreamAuroraPrimary.getArgb(), dreamAuroraSecondary.getArgb());
    }
    public boolean isDreamWorldTweaksPaletteSelected() {
        return dreamSkyPaletteMode.get() == SkyPaletteMode.WORLD_TWEAKS;
    }
    public boolean isDreamAuroraEnabled() { return skyboxMode.get() == SkyboxMode.DREAMCORE && dreamAurora.get(); }
    public float dreamAuroraIntensity() { return dreamAuroraIntensity.get(); }
    public float dreamAuroraSpeed() { return dreamAuroraSpeed.get(); }

    @SettingId("vegetation_wind") private final BooleanValue vegetationWind = windCompatibility(new BooleanValue("vegetation_wind", true));
    @SettingId("wind_grass") private final NumberValue<Float> windGrass = windCompatibility(new NumberValue<Float>("wind_grass", .60f, 0f, 1f).visibleWhen(vegetationWind::get));
    @SettingId("wind_leaves") private final NumberValue<Float> windLeaves = windCompatibility(new NumberValue<Float>("wind_leaves", .45f, 0f, 1f).visibleWhen(vegetationWind::get));
    @SettingId("wind_speed") private final NumberValue<Float> windSpeed = windCompatibility(new NumberValue<Float>("wind_speed", .50f, 0f, 1f).visibleWhen(vegetationWind::get));
    @SettingId("wind_gusts") private final BooleanValue windGusts = windCompatibility(new BooleanValue("wind_gusts", true).visibleWhen(vegetationWind::get));

    private <V extends ConfigValue<?>> V windCompatibility(V value) {
        value.unavailableWhen(() -> IrisRuntime.isModLoaded() || !FabricLoader.getInstance().isModLoaded("sodium"),
                () -> I18n.get("setting.reimaginedvisual.vegetation_wind.requires_sodium"));
        return value;
    }
    public boolean isVegetationWindEnabled() { return isEnabled() && vegetationWind.get() && !IrisRuntime.isModLoaded() && FabricLoader.getInstance().isModLoaded("sodium"); }
    public float windGrassStrength() { return windGrass.get(); }
    public float windLeavesStrength() { return windLeaves.get(); }
    public float windSpeed() { return windSpeed.get(); }
    public boolean hasWindGusts() { return windGusts.get(); }

    @SettingId("fireflies") private final BooleanValue fireflies = new BooleanValue("fireflies", true);
    @SettingId("firefly_color_mode") private final EnumValue<FireflyColorMode> fireflyColorMode = new EnumValue<>("firefly_color_mode", FireflyColorMode.THEME, FireflyColorMode.values()).visibleWhen(fireflies::get);
    @SettingId("firefly_color") private final RGBColorValue fireflyColor = new RGBColorValue("firefly_color", "#FFD65A").visibleWhen(() -> fireflies.get() && fireflyColorMode.get() == FireflyColorMode.CUSTOM);
    @SettingId("firefly_count") private final NumberValue<Integer> fireflyCount = new NumberValue<Integer>("firefly_count", 90, 10, 300).visibleWhen(fireflies::get);
    @SettingId("firefly_radius") private final NumberValue<Float> fireflyRadius = new NumberValue<Float>("firefly_radius", 28f, 8f, 48f).visibleWhen(fireflies::get);
    @SettingId("firefly_size") private final NumberValue<Float> fireflySize = new NumberValue<Float>("firefly_size", 1f, .3f, 2f).visibleWhen(fireflies::get);
    @SettingId("firefly_glow") private final NumberValue<Float> fireflyGlow = new NumberValue<Float>("firefly_glow", 1f, .1f, 2f).visibleWhen(fireflies::get);
    @SettingId("firefly_speed") private final NumberValue<Float> fireflySpeed = new NumberValue<Float>("firefly_speed", 1f, .25f, 2f).visibleWhen(fireflies::get);
    @SettingId("firefly_night_only") private final BooleanValue fireflyNightOnly = new BooleanValue("firefly_night_only", true).visibleWhen(fireflies::get);
    private final CanopyFireflies canopyFireflies = new CanopyFireflies();

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || !fireflies.get() || mc.level == null || mc.player == null) {
            canopyFireflies.clear();
            return;
        }
        int primary = fireflyColor.getArgb(), secondary = primary;
        if (fireflyColorMode.get() == FireflyColorMode.THEME) {
            var accent = Themes.hudAccentGradient();
            primary = accent.start();
            secondary = accent.end();
        }
        canopyFireflies.render(renderer, mc, fireflyCount.get(), fireflyRadius.get(),
                fireflySize.get(), fireflyGlow.get(), fireflySpeed.get(), fireflyNightOnly.get(), primary, secondary);
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) { canopyFireflies.clear(); }

    private final DreamFroxelCloudRenderer dreamCloudRenderer = new DreamFroxelCloudRenderer();
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId(SETTING_RAIN_DENSITY) private final NumberValue<Float> proceduralRainDensity = new NumberValue<Float>("reimaginedVisualRainDensity", 1.0f, 0.4f, 2.0f).visibleWhen(this::isProceduralRainSelected);
    @SettingId(SETTING_RAIN_DISTANCE) private final NumberValue<Integer> proceduralRainDistance = new NumberValue<Integer>("reimaginedVisualRainDistance", 96, 32, 120).visibleWhen(this::isProceduralRainSelected);
    private final ProceduralRainRenderer proceduralRainRenderer = new ProceduralRainRenderer();
    @SettingId(SETTING_DOF_FAR_START) private final NumberValue<Float> dofFarStart =
            depthOfFieldNotAppliedWithIris(new NumberValue<Float>("reimaginedVisualDofFarStart", 4.0f, 0.0f, 512.0f).visibleWhen(this::isDepthOfFieldSettingsVisible));
    @SettingId(SETTING_DOF_FAR_TRANSITION) private final NumberValue<Float> dofFarTransition =
            depthOfFieldNotAppliedWithIris(new NumberValue<Float>("reimaginedVisualDofFarTransition", 24.0f, 1.0f, 1024.0f).visibleWhen(this::isDepthOfFieldSettingsVisible));
    @SettingId(SETTING_DOF_STRENGTH) private final NumberValue<Float> dofStrength =
            depthOfFieldNotAppliedWithIris(new NumberValue<Float>("reimaginedVisualDofStrength", 0.65f, 0.0f, 1.5f).visibleWhen(this::isDepthOfFieldSettingsVisible));
    @SettingId(SETTING_DOF_MAX_RADIUS) private final NumberValue<Float> dofMaxRadius =
            depthOfFieldNotAppliedWithIris(new NumberValue<Float>("reimaginedVisualDofMaxRadius", 8.0f, 0.0f, 32.0f).visibleWhen(this::isDepthOfFieldSettingsVisible));
    @SettingId(SETTING_DOF_QUALITY) private final EnumValue<DepthOfFieldQuality> dofQuality =
            depthOfFieldNotAppliedWithIris(new EnumValue<>("reimaginedVisualDofQuality", DepthOfFieldQuality.MEDIUM, DepthOfFieldQuality.values()).visibleWhen(this::isDepthOfFieldSettingsVisible));
    @SettingId(SETTING_DOF_DEBUG_COC) private final BooleanValue dofDebugCoc =
            depthOfFieldNotAppliedWithIris(new BooleanValue("reimaginedVisualDofDebugCoc", false).visibleWhen(this::isDepthOfFieldSettingsVisible));
    private boolean depthSamplerSupported = true;
    private boolean dofFocusResolveSupported = true;
    private boolean dofComputeSupported = true;

    private static List<BooleanGroupValue.Member> createDefaultEffects() {
        return List.of(EFFECT_SHADER_SKY, EFFECT_DEPTH_OF_FIELD, EFFECT_PROCEDURAL_RAIN);
    }

    private static ReimaginedVisual module() {
        return Modules.get(ReimaginedVisual.class);
    }

    public boolean isShaderSkyboxEnabled() {
        return isEnabled() && isEffectSelected(EFFECT_SHADER_SKY);
    }

    public boolean isDreamCloudsRequested() { return isEnabled() && dreamClouds.get(); }

    public boolean areDreamCloudsEnabled() {
        return isDreamCloudsRequested() && dreamCloudCoverage.get() > 0.001f;
    }

    private boolean areDreamCloudSettingsVisible() {
        return dreamClouds.get();
    }

    public float dreamCloudHeight() { return dreamCloudHeight.get(); }
    public float dreamCloudThickness() { return dreamCloudThickness.get(); }
    public float dreamCloudCoverage() { return dreamCloudCoverage.get(); }
    public float dreamCloudScale() { return dreamCloudScale.get(); }
    public float dreamCloudDensity() { return dreamCloudDensity.get(); }
    public DreamCloudQuality dreamCloudQuality() { return dreamCloudQuality.get(); }
    public boolean areDreamFarCloudsEnabled() { return areDreamCloudsEnabled() && dreamFarClouds.get(); }
    public boolean areDreamCirrusEnabled() { return areDreamCloudsEnabled() && dreamCirrus.get(); }
    public DreamFroxelCloudRenderer dreamCloudRenderer() { return dreamCloudRenderer; }

    /** Only replace vanilla precipitation while the GPU implementation is healthy. */
    public static boolean isProceduralRainEnabledStatic() {
        ReimaginedVisual module = module();
        return module != null && module.isEnabled() && module.isProceduralRainSelected()
                && module.proceduralRainRenderer.healthy();
    }

    /** Weather extraction must not hide vanilla rain before GPU precipitation has rendered. */
    public static boolean shouldSuppressVanillaRainStatic() {
        ReimaginedVisual module = module();
        return module != null && isProceduralRainEnabledStatic()
                && module.mc != null && module.mc.level != null
                && module.proceduralRainRenderer.recentlySubmittedForWorld(module.mc.level);
    }

    private boolean isProceduralRainSelected() {
        return isEffectSelected(EFFECT_PROCEDURAL_RAIN);
    }

    public float getProceduralRainDensity() {
        return proceduralRainDensity.get();
    }

    public int getProceduralRainDistance() {
        return proceduralRainDistance.get();
    }

    @Override
    public boolean isActive() {
        return isEnabled()
                && isEffectSelected(EFFECT_DEPTH_OF_FIELD)
                && mc != null
                && mc.player != null
                && mc.level != null
                && !isDepthOfFieldBlockedByIris()
                && depthSamplerSupported;
    }

    public boolean needsWorldSceneDepthCapture() {
        return isActive() || isProceduralRainEnabledStatic();
    }

    public boolean needsPreTranslucentDepthCapture() {
        return false;
    }

    public boolean needsResolvedMainDepthCapture() {
        return isProceduralRainEnabledStatic();
    }

    @Override
    public int getPriority() {
        return 3;
    }

    @Override
    public Phase getPhase() {
        return Phase.PRE_HAND;
    }

    @Override
    public boolean render(GpuTextureView src, GpuTextureView dst, float tickDelta) {
        return false;
    }

    @Override
    public boolean prefersStorageOutput(CombatantRhi rhi) {
        return dofComputeSupported && isActive() && PostProcessExecutionPolicy.useCompute(rhi);
    }

    @Override
    public boolean render(PostProcessExecutionContext execution) {
        if (execution == null) return false;
        return renderDepthOfField(
                execution.context(), execution.source(), execution.destination(),
                execution.rhi(), execution.destinationStorage());
    }

    @Override
    public boolean render(PostProcessContext context, GpuTextureView src, GpuTextureView dst) {
        return renderDepthOfField(context, src, dst, CombatantRenderSystem.rhi(), null);
    }

    private boolean renderDepthOfField(PostProcessContext context,
                                       GpuTextureView src,
                                       GpuTextureView dst,
                                       CombatantRhi rhi,
                                       RhiStorageImage destinationStorage) {
        if (!isActive() || context == null || src == null || dst == null) {
            return false;
        }

        DepthBindings depth = resolveDepthBindings(context);
        if (!depth.hasAnyDepth()) {
            if (!dofDebugCoc.get()) {
                return false;
            }
            depth = DepthBindings.empty();
        }

        buildProjection();
        boolean focusTextureReady;

        try {
            FullScreenRenderer.ensureInit();

            if (dofComputeSupported && dofComputeBackend.supported(rhi, destinationStorage)) {
                try {
                    dofComputeBackend.render(
                            rhi, destinationStorage, src,
                            depth.mainOr(src), depth.translucentOr(src), depth.itemEntityOr(src),
                            depth.particlesOr(src), depth.weatherOr(src), depth.cloudsOr(src),
                            PostProcessManager.getSampler(), dofProjection,
                            context.width(), context.height(),
                            0.0f, 0.0f, dofFarStart.get(), dofFarTransition.get(),
                            dofStrength.get(), dofMaxRadius.get(), dofQuality.get().taps(), 0.85f,
                            dofDebugCoc.get(),
                            depth.hasMain(), depth.hasTranslucent(), depth.hasItemEntity(),
                            depth.hasParticles(), depth.hasWeather(), depth.hasClouds());
                    PostProcessExecutionPolicy.logComputeActive("depth-of-field", "Depth of Field");
                    return true;
                } catch (Throwable t) {
                    dofComputeSupported = false;
                    PostProcessExecutionPolicy.warnRuntimeFallback("depth-of-field", "Depth of Field", t);
                    dofComputeBackend.close();
                }
            }

            // Raster autofocus is only needed by the compatibility path. Compute resolves the
            // same single frame-invariant focus texel with a tiny dispatch.
            focusTextureReady = depth.hasAnyDepth() && ensureDofFocusTarget();
            DepthOfFieldUniforms.update(
                    dofProjection,
                    context.width(),
                    context.height(),
                    0.0f,
                    0.0f,
                    dofFarStart.get(),
                    dofFarTransition.get(),
                    dofStrength.get(),
                    dofMaxRadius.get(),
                    dofQuality.get().taps(),
                    0.85f,
                    dofDebugCoc.get(),
                    focusTextureReady,
                    depth.hasMain(),
                    depth.hasTranslucent(),
                    depth.hasItemEntity(),
                    depth.hasParticles(),
                    depth.hasWeather(),
                    depth.hasClouds()
            );
            if (focusTextureReady) {
                FullScreenRenderer.begin("Combatant DepthOfField Focus")
                        .attachment(dofFocusTarget)
                        .pipeline(DepthOfFieldPipelines.DEPTH_OF_FIELD_FOCUS)
                        .uniform("DepthOfField", DepthOfFieldUniforms.get())
                        .sampler("u_MainDepth", depth.mainOr(src), PostProcessManager.getSampler())
                        .sampler("u_TranslucentDepth", depth.translucentOr(src), PostProcessManager.getSampler())
                        .sampler("u_ItemEntityDepth", depth.itemEntityOr(src), PostProcessManager.getSampler())
                        .sampler("u_ParticlesDepth", depth.particlesOr(src), PostProcessManager.getSampler())
                        .sampler("u_WeatherDepth", depth.weatherOr(src), PostProcessManager.getSampler())
                        .sampler("u_CloudsDepth", depth.cloudsOr(src), PostProcessManager.getSampler())
                        .end();
            }
            FullScreenRenderer.begin("Combatant DepthOfField Pass")
                    .attachment(dst)
                    .pipeline(DepthOfFieldPipelines.DEPTH_OF_FIELD)
                    .uniform("DepthOfField", DepthOfFieldUniforms.get())
                    .sampler("u_Texture", src, PostProcessManager.getSampler())
                    .sampler("u_FocusTexture", focusTextureReady ? dofFocusTarget.getColorTextureView() : src,
                            PostProcessManager.getSampler())
                    .sampler("u_MainDepth", depth.mainOr(src), PostProcessManager.getSampler())
                    .sampler("u_TranslucentDepth", depth.translucentOr(src), PostProcessManager.getSampler())
                    .sampler("u_ItemEntityDepth", depth.itemEntityOr(src), PostProcessManager.getSampler())
                    .sampler("u_ParticlesDepth", depth.particlesOr(src), PostProcessManager.getSampler())
                    .sampler("u_WeatherDepth", depth.weatherOr(src), PostProcessManager.getSampler())
                    .sampler("u_CloudsDepth", depth.cloudsOr(src), PostProcessManager.getSampler())
                    .end();
        } catch (Throwable t) {
            depthSamplerSupported = false;
            DebugLog.warnOnce(
                    "depth-of-field-depth-sampler-fallback",
                    "Depth of Field depth sampler path failed; disabling depth sampling for this session",
                    t);
            return false;
        }

        return true;
    }

    private boolean ensureDofFocusTarget() {
        if (!dofFocusResolveSupported) return false;
        try {
            if (dofFocusTarget == null) {
                dofFocusTarget = new TextureTarget("combatant-depth-of-field-focus", 1, 1, GpuFormat.RGBA8_UNORM, null);
            }
            return dofFocusTarget.getColorTextureView() != null;
        } catch (Throwable t) {
            dofFocusResolveSupported = false;
            closeDofFocusTarget();
            DebugLog.warnOnce(
                    "depth-of-field-focus-fragment-fallback",
                    "Depth of Field focus resolve failed; using fragment fallback for this session",
                    t);
            return false;
        }
    }

    private void closeDofFocusTarget() {
        if (dofFocusTarget == null) return;
        dofFocusTarget.destroyBuffers();
        dofFocusTarget = null;
    }

    private void buildProjection() {
        Matrix4f projection = CombatantWorldMatrices.renderProjectionMatrix();
        if (projection == null) {
            projection = RenderState.worldProjection;
        }
        dofProjection.set(projection);
    }

    @Override
    public void onEnable() {
        proceduralRainRenderer.reset();
        dreamCloudRenderer.reset();
        depthSamplerSupported = true;
        dofFocusResolveSupported = true;
        dofComputeSupported = true;
    }

    @Override
    public void onDisable() {
        canopyFireflies.clear();
        proceduralRainRenderer.reset();
        dreamCloudRenderer.close();
        closeDofFocusTarget();
        dofComputeBackend.close();
    }

    @Override
    public void releaseBackendResources(CombatantRhi owner) {
        dofComputeBackend.release(owner);
        proceduralRainRenderer.releaseBackendResources(owner);
        dreamCloudRenderer.release(owner);
        closeDofFocusTarget();
        dofComputeSupported = true;
        dofFocusResolveSupported = true;
    }

    private DepthBindings resolveDepthBindings(PostProcessContext context) {
        return resolveWorldSceneDepth();
    }

    private DepthBindings resolveWorldSceneDepth() {
        if (IrisSceneDepth.isValid()) {
            return new DepthBindings(
                    IrisSceneDepth.mainDepthView(),
                    IrisSceneDepth.preTranslucentDepthView(),
                    IrisSceneDepth.preHandDepthView(),
                    null,
                    null,
                    null
            );
        }
        if (!WorldSceneDepth.isValid() || !WorldSceneDepth.hasMain()) {
            return DepthBindings.empty();
        }
        return new DepthBindings(
                WorldSceneDepth.mainDepthView(),
                WorldSceneDepth.translucentDepthView(),
                WorldSceneDepth.itemEntityDepthView(),
                WorldSceneDepth.particlesDepthView(),
                WorldSceneDepth.weatherDepthView(),
                null
        );
    }

    private boolean isShaderSkyboxSettingsVisible() {
        return isEffectSelected(EFFECT_SHADER_SKY);
    }

    private boolean isShaderSkyboxBlockedByIris() {
        return IrisRuntime.isModLoaded();
    }

    private String shaderSkyboxIrisReason() {
        String translated = I18n.get(IRIS_SHADER_SKYBOX_REASON_KEY);
        return IRIS_SHADER_SKYBOX_REASON_KEY.equals(translated) ? IRIS_SHADER_SKYBOX_REASON_FALLBACK : translated;
    }

    private <V extends ConfigValue<?>> V shaderSkyboxNotAppliedWithIris(V value) {
        value.unavailableWhen(this::isShaderSkyboxBlockedByIris, this::shaderSkyboxIrisReason);
        return value;
    }

    public static boolean isDepthOfFieldRequestedStatic() {
        ReimaginedVisual module = module();
        return module != null && module.isEnabled() && module.isEffectSelected(EFFECT_DEPTH_OF_FIELD);
    }

    public static boolean isDepthOfFieldActiveStatic() {
        ReimaginedVisual module = module();
        return module != null && module.isActive();
    }

    private boolean isDepthOfFieldBlockedByIris() {
        return IrisRuntime.isShaderpackRendererActive()
                && !combatant.client.render.iris.IrisCompatibilityGuards.supportsCombatantDepthOfField();
    }

    private String depthOfFieldIrisReason() {
        String translated = I18n.get(IRIS_DOF_REASON_KEY);
        return IRIS_DOF_REASON_KEY.equals(translated) ? IRIS_DOF_REASON_FALLBACK : translated;
    }

    private <V extends ConfigValue<?>> V depthOfFieldNotAppliedWithIris(V value) {
        value.unavailableWhen(this::isDepthOfFieldBlockedByIris, this::depthOfFieldIrisReason);
        return value;
    }

    private boolean isDepthOfFieldSettingsVisible() {
        return isEffectSelected(EFFECT_DEPTH_OF_FIELD);
    }

    private boolean isEffectSelected(BooleanGroupValue.Member effect) {
        return effects.get(effect);
    }

    private record DepthBindings(
            GpuTextureView main,
            GpuTextureView translucent,
            GpuTextureView itemEntity,
            GpuTextureView particles,
            GpuTextureView weather,
            GpuTextureView clouds
    ) {
        static DepthBindings empty() {
            return new DepthBindings(null, null, null, null, null, null);
        }

        static DepthBindings single(GpuTextureView depth) {
            return new DepthBindings(depth, null, null, null, null, null);
        }

        boolean hasAnyDepth() {
            return primary() != null;
        }

        boolean hasMain() {
            return main != null;
        }

        boolean hasTranslucent() {
            return translucent != null;
        }

        boolean hasItemEntity() {
            return itemEntity != null;
        }

        boolean hasParticles() {
            return particles != null;
        }

        boolean hasWeather() {
            return weather != null;
        }

        boolean hasClouds() {
            return clouds != null;
        }

        GpuTextureView primary() {
            if (main != null) return main;
            if (translucent != null) return translucent;
            if (itemEntity != null) return itemEntity;
            if (particles != null) return particles;
            if (weather != null) return weather;
            return clouds;
        }

        GpuTextureView mainOr(GpuTextureView placeholder) {
            return main != null ? main : firstOr(placeholder);
        }

        GpuTextureView translucentOr(GpuTextureView placeholder) {
            return translucent != null ? translucent : firstOr(placeholder);
        }

        GpuTextureView itemEntityOr(GpuTextureView placeholder) {
            return itemEntity != null ? itemEntity : firstOr(placeholder);
        }

        GpuTextureView particlesOr(GpuTextureView placeholder) {
            return particles != null ? particles : firstOr(placeholder);
        }

        GpuTextureView weatherOr(GpuTextureView placeholder) {
            return weather != null ? weather : firstOr(placeholder);
        }

        GpuTextureView cloudsOr(GpuTextureView placeholder) {
            return clouds != null ? clouds : firstOr(placeholder);
        }

        private GpuTextureView firstOr(GpuTextureView placeholder) {
            GpuTextureView primary = primary();
            return primary != null ? primary : placeholder;
        }
    }
}
