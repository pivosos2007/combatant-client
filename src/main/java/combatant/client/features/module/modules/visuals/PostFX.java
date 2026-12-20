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
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.render.engine.hdr.HdrScene;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.uniform.impl.BloomUniforms;
import combatant.client.render.engine.uniform.impl.PostFXUniforms;
import combatant.client.runtime.error.ErrorHandler;
import net.minecraft.client.Minecraft;

@ModuleInfo(id = "postfx", displayName = "PostFX", category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.postfx.description")
public class PostFX extends Module implements PostProcessPass, PostProcessManager.Owner {
    private final PostProcessPass bloomPass = new BloomPass();

    @Override
    public List<PostProcessPass> postProcessPasses() {
        return List.of(bloomPass, this);
    }


    private static final String SETTING_PRESET = "preset";
    private static final String SETTING_LUT_PRESET = "lut_preset";
    private static final String SETTING_LUT_STRENGTH = "lut_strength";
    private static final String SETTING_TONE_MAP = "tone_map";
    private static final String SETTING_EXPOSURE = "exposure";
    private static final String SETTING_GAMMA = "gamma";
    private static final String SETTING_CONTRAST = "contrast";
    private static final String SETTING_SATURATION = "saturation";
    private static final String SETTING_VIBRANCE = "vibrance";
    private static final String SETTING_TEMPERATURE = "temperature";
    private static final String SETTING_TINT = "tint";
    private static final String SETTING_VIGNETTE_STRENGTH = "vignette_strength";
    private static final String SETTING_VIGNETTE_RADIUS = "vignette_radius";
    private static final String SETTING_VIGNETTE_SOFTNESS = "vignette_softness";
    private static final String SETTING_GRAIN_AMOUNT = "grain_amount";
    private static final String SETTING_GRAIN_SIZE = "grain_size";
    private static final String SETTING_SHARPEN = "sharpen";
    private static final String SETTING_CHROMA = "chromatic";
    private static final String SETTING_SHADOW_TINT = "shadow_tint";
    private static final String SETTING_SHADOW_STRENGTH = "shadow_strength";
    private static final String SETTING_MID_TINT = "mid_tint";
    private static final String SETTING_MID_STRENGTH = "mid_strength";
    private static final String SETTING_HIGH_TINT = "high_tint";
    private static final String SETTING_HIGH_STRENGTH = "high_strength";
    private static final String SETTING_BLOOM_ENABLED = "bloom_enabled";
    private static final String SETTING_BLOOM_THRESHOLD = "bloom_threshold";
    private static final String SETTING_BLOOM_INTENSITY = "bloom_intensity";
    private static final String SETTING_BLOOM_RADIUS = "bloom_radius";
    private static final String SETTING_BLOOM_SOFT_KNEE = "bloom_soft_knee";
    private static final String SETTING_BLOOM_TINT = "bloom_tint";
    private final Minecraft mc = Minecraft.getInstance();

    @SettingId(SETTING_PRESET) private final ModeValue preset =
            new ModeValue("postFxPreset", "Vanilla", "Vanilla", "Soft", "Warm", "Cool", "Cinema", "Vibrant", "Custom");

    @SettingId(SETTING_LUT_PRESET) private final ModeValue lutPreset =
            new ModeValue("postFxLutPreset", "Identity", "Identity", "Warm", "Cool").visibleWhen(this::isCustomPreset);

    @SettingId(SETTING_LUT_STRENGTH) private final NumberValue<Float> lutStrength =
            new NumberValue<Float>("postFxLutStrength", 0.15f, 0.0f, 1.0f).visibleWhen(this::isCustomPreset);

    @SettingId(SETTING_TONE_MAP) private final ModeValue toneMap =
            new ModeValue("postFxToneMap", "None", "None", "Filmic").visibleWhen(this::isCustomPreset);

    @SettingId(SETTING_EXPOSURE) private final NumberValue<Float> exposure =
            new NumberValue<Float>("postFxExposure", 0.0f, -1.0f, 1.0f).visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_GAMMA) private final NumberValue<Float> gamma =
            new NumberValue<Float>("postFxGamma", 1.0f, 0.5f, 2.5f).visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_CONTRAST) private final NumberValue<Float> contrast =
            new NumberValue<Float>("postFxContrast", 1.0f, 0.0f, 2.0f).visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_SATURATION) private final NumberValue<Float> saturation =
            new NumberValue<Float>("postFxSaturation", 1.0f, 0.0f, 2.0f).visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_VIBRANCE) private final NumberValue<Float> vibrance =
            new NumberValue<Float>("postFxVibrance", 1.0f, 0.0f, 2.0f).visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_TEMPERATURE) private final NumberValue<Float> temperature =
            new NumberValue<Float>("postFxTemperature", 0.0f, -1.0f, 1.0f).visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_TINT) private final NumberValue<Float> tint =
            new NumberValue<Float>("postFxTint", 0.0f, -1.0f, 1.0f).visibleWhen(this::isCustomPreset);

    @SettingId(SETTING_VIGNETTE_STRENGTH) private final NumberValue<Float> vignetteStrength =
            new NumberValue<Float>("postFxVignetteStrength", 0.08f, 0.0f, 1.0f).visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_VIGNETTE_RADIUS) private final NumberValue<Float> vignetteRadius =
            new NumberValue<Float>("postFxVignetteRadius", 0.55f, 0.0f, 1.0f).visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_VIGNETTE_SOFTNESS) private final NumberValue<Float> vignetteSoftness =
            new NumberValue<Float>("postFxVignetteSoftness", 0.35f, 0.01f, 1.0f).visibleWhen(this::isCustomPreset);

    @SettingId(SETTING_GRAIN_AMOUNT) private final NumberValue<Float> grainAmount =
            new NumberValue<Float>("postFxGrainAmount", 0.0f, 0.0f, 0.25f).visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_GRAIN_SIZE) private final NumberValue<Float> grainSize =
            new NumberValue<Float>("postFxGrainSize", 1.0f, 0.25f, 2.0f).visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_SHARPEN) private final NumberValue<Float> sharpen =
            new NumberValue<Float>("postFxSharpen", 0.05f, -0.5f, 1.0f);
    @SettingId(SETTING_CHROMA) private final NumberValue<Float> chromatic =
            new NumberValue<Float>("postFxChromatic", 0.0f, 0.0f, 0.5f);

    @SettingId(SETTING_SHADOW_TINT) private final RGBColorValue shadowTint =
            new RGBColorValue("postFxShadowTint", "#FFFFFF").visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_SHADOW_STRENGTH) private final NumberValue<Float> shadowStrength =
            new NumberValue<Float>("postFxShadowStrength", 0.0f, 0.0f, 1.0f).visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_MID_TINT) private final RGBColorValue midTint =
            new RGBColorValue("postFxMidTint", "#FFFFFF").visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_MID_STRENGTH) private final NumberValue<Float> midStrength =
            new NumberValue<Float>("postFxMidStrength", 0.0f, 0.0f, 1.0f).visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_HIGH_TINT) private final RGBColorValue highTint =
            new RGBColorValue("postFxHighTint", "#FFFFFF").visibleWhen(this::isCustomPreset);
    @SettingId(SETTING_HIGH_STRENGTH) private final NumberValue<Float> highStrength =
            new NumberValue<Float>("postFxHighStrength", 0.0f, 0.0f, 1.0f).visibleWhen(this::isCustomPreset);

    @SettingId(SETTING_BLOOM_ENABLED) private final BooleanValue bloomEnabled =
            new BooleanValue("postFxBloomEnabled", false);
    @SettingId(SETTING_BLOOM_THRESHOLD) private final NumberValue<Float> bloomThreshold =
            new NumberValue<Float>("postFxBloomThreshold", 0.78f, 0.1f, 2.0f).visibleWhen(this::isBloomEnabled);
    @SettingId(SETTING_BLOOM_INTENSITY) private final NumberValue<Float> bloomIntensity =
            new NumberValue<Float>("postFxBloomIntensity", 0.45f, 0.0f, 2.5f).visibleWhen(this::isBloomEnabled);
    @SettingId(SETTING_BLOOM_RADIUS) private final NumberValue<Float> bloomRadius =
            new NumberValue<Float>("postFxBloomRadius", 2.0f, 0.5f, 6.0f).visibleWhen(this::isBloomEnabled);
    @SettingId(SETTING_BLOOM_SOFT_KNEE) private final NumberValue<Float> bloomSoftKnee =
            new NumberValue<Float>("postFxBloomSoftKnee", 0.5f, 0.0f, 1.0f).visibleWhen(this::isBloomEnabled);
    @SettingId(SETTING_BLOOM_TINT) private final RGBColorValue bloomTint =
            new RGBColorValue("postFxBloomTint", "#FFFFFF").visibleWhen(this::isBloomEnabled);

    private final float[] ubo = new float[PostFXUniforms.FLOAT_COUNT];

    public static boolean isActiveStatic() {
        PostFX module = Modules.get(PostFX.class);
        return module != null && module.isActive();
    }

    @Override
    public boolean isActive() {
        return isEnabled() && clientReady();
    }

    boolean clientReady() {
        return mc != null && mc.player != null && mc.level != null;
    }

    @Override
    public int getPriority() {
        return 5;
    }

    @Override
    public Phase getPhase() {
        return Phase.POST_HAND;
    }

    @Override
    public boolean render(PostProcessExecutionContext execution) {
        if (execution == null) return false;
        GpuTextureView src = execution.source();
        GpuTextureView dst = execution.destination();
        if (!isActive()) return false;
        if (src == null || dst == null) return false;

        FullScreenRenderer.ensureInit();

        String presetName = preset.get();
        boolean isCustom = isCustomPreset(presetName);

        float lutMode = resolveLutMode(presetName, isCustom);
        GpuTextureView lutView = src;

        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();
        float invW = w > 0 ? 1.0f / w : 0.0f;
        float invH = h > 0 ? 1.0f / h : 0.0f;
        float time = (System.currentTimeMillis() % 100000L) / 1000.0f;

        boolean lutAvailable = lutMode > 0.0f;
        fillUniforms(invW, invH, time, presetName, isCustom, lutAvailable);
        ubo[31] = lutMode;
        PostFXUniforms.update(ubo);

        FullScreenRenderer.begin("Combatant Fullscreen Pass")
                .attachment(dst)
                .pipeline(ScreenEffectPipelines.POST_FX)
                .uniform("PostFX", PostFXUniforms.get())
                .sampler("u_Texture", src, PostProcessManager.getSampler())
                .sampler("u_Lut", lutView, PostProcessManager.getSampler())
                .end();

        return true;
    }

    private void fillUniforms(float invW, float invH, float time, String presetName, boolean isCustom, boolean lutAvailable) {
        if (isCustom) {
            ubo[0] = exposure.get();
            ubo[1] = gamma.get();
            ubo[2] = contrast.get();
            ubo[3] = saturation.get();

            ubo[4] = vibrance.get();
            ubo[5] = temperature.get();
            ubo[6] = tint.get();
            ubo[7] = lutStrength.get();

            ubo[8] = vignetteStrength.get();
            ubo[9] = vignetteRadius.get();
            ubo[10] = vignetteSoftness.get();
            ubo[11] = chromatic.get();

            ubo[12] = grainAmount.get();
            ubo[13] = grainSize.get();
            ubo[14] = sharpen.get();
            ubo[15] = "Filmic".equalsIgnoreCase(toneMap.get()) ? 1.0f : 0.0f;

            fillColor(ubo, 16, shadowTint.getArgb(), shadowStrength.get());
            fillColor(ubo, 20, midTint.getArgb(), midStrength.get());
            fillColor(ubo, 24, highTint.getArgb(), highStrength.get());
        } else {
            applyPreset(presetName);
        }

        // Always allow user tuning for these, even on presets.
        ubo[11] = chromatic.get();
        ubo[14] = sharpen.get();

        if (!lutAvailable) {
            ubo[7] = 0.0f;
        }

        ubo[28] = invW;
        ubo[29] = invH;
        ubo[30] = time;
        ubo[31] = 0.0f;
    }

    private void fillColor(float[] out, int offset, int argb, float strength) {
        float r = ((argb >> 16) & 0xFF) / 255.0f;
        float g = ((argb >> 8) & 0xFF) / 255.0f;
        float b = (argb & 0xFF) / 255.0f;
        out[offset] = r;
        out[offset + 1] = g;
        out[offset + 2] = b;
        out[offset + 3] = strength;
    }

    private float resolveLutMode(String presetName, boolean isCustom) {
        String pick = isCustom ? lutPreset.get() : presetName;
        return switch (pick) {
            case "Warm", "Cinema" -> 1.0f;
            case "Cool" -> 2.0f;
            default -> 0.0f;
        };
    }

    private boolean isCustomPreset() {
        return isCustomPreset(preset.get());
    }

    private boolean isCustomPreset(String name) {
        return "Custom".equalsIgnoreCase(name);
    }

    private boolean isBloomEnabled() {
        return bloomEnabled.get();
    }

    private void applyPreset(String name) {
        String presetName = name == null ? "Vanilla" : name;
        switch (presetName) {
            case "Soft" -> fillPresetSoft();
            case "Warm" -> fillPresetWarm();
            case "Cool" -> fillPresetCool();
            case "Cinema" -> fillPresetCinema();
            case "Vibrant" -> fillPresetVibrant();
            default -> fillPresetVanilla();
        }
    }

    private void fillPresetVanilla() {
        ubo[0] = 0.0f;   // exposure
        ubo[1] = 1.0f;   // gamma
        ubo[2] = 1.0f;   // contrast
        ubo[3] = 1.0f;   // saturation
        ubo[4] = 1.0f;   // vibrance
        ubo[5] = 0.0f;   // temp
        ubo[6] = 0.0f;   // tint
        ubo[7] = 0.0f;   // lut strength
        ubo[8] = 0.08f;  // vignette strength
        ubo[9] = 0.55f;  // vignette radius
        ubo[10] = 0.35f; // vignette softness
        ubo[11] = 0.0f;  // chroma
        ubo[12] = 0.0f;  // grain amount
        ubo[13] = 1.0f;  // grain size
        ubo[14] = 0.05f; // sharpen
        ubo[15] = 0.0f;  // tone map none
        fillColor(ubo, 16, 0xFFFFFFFF, 0.0f);
        fillColor(ubo, 20, 0xFFFFFFFF, 0.0f);
        fillColor(ubo, 24, 0xFFFFFFFF, 0.0f);
    }

    private void fillPresetSoft() {
        ubo[0] = 0.0f;
        ubo[1] = 1.0f;
        ubo[2] = 1.0f;
        ubo[3] = 1.01f;
        ubo[4] = 1.0f;
        ubo[5] = 0.0f;
        ubo[6] = 0.0f;
        ubo[7] = 0.18f;
        ubo[8] = 0.08f;
        ubo[9] = 0.55f;
        ubo[10] = 0.35f;
        ubo[11] = 0.01f;
        ubo[12] = 0.0f;
        ubo[13] = 1.0f;
        ubo[14] = 0.05f;
        ubo[15] = 0.0f;
        fillColor(ubo, 16, 0xFFFFFFFF, 0.0f);
        fillColor(ubo, 20, 0xFFFFFFFF, 0.0f);
        fillColor(ubo, 24, 0xFFFFFFFF, 0.0f);
    }

    private void fillPresetWarm() {
        ubo[0] = 0.0f;
        ubo[1] = 1.0f;
        ubo[2] = 1.01f;
        ubo[3] = 1.02f;
        ubo[4] = 1.01f;
        ubo[5] = 0.03f;
        ubo[6] = 0.01f;
        ubo[7] = 0.18f;
        ubo[8] = 0.08f;
        ubo[9] = 0.55f;
        ubo[10] = 0.35f;
        ubo[11] = 0.01f;
        ubo[12] = 0.0f;
        ubo[13] = 1.0f;
        ubo[14] = 0.05f;
        ubo[15] = 0.0f;
        fillColor(ubo, 16, 0xFFFFFFFF, 0.0f);
        fillColor(ubo, 20, 0xFFFFFFFF, 0.0f);
        fillColor(ubo, 24, 0xFFFFFFFF, 0.0f);
    }

    private void fillPresetCool() {
        ubo[0] = 0.0f;
        ubo[1] = 1.0f;
        ubo[2] = 1.01f;
        ubo[3] = 1.0f;
        ubo[4] = 1.01f;
        ubo[5] = -0.04f;
        ubo[6] = 0.0f;
        ubo[7] = 0.18f;
        ubo[8] = 0.08f;
        ubo[9] = 0.55f;
        ubo[10] = 0.35f;
        ubo[11] = 0.01f;
        ubo[12] = 0.0f;
        ubo[13] = 1.0f;
        ubo[14] = 0.05f;
        ubo[15] = 0.0f;
        fillColor(ubo, 16, 0xFFFFFFFF, 0.0f);
        fillColor(ubo, 20, 0xFFFFFFFF, 0.0f);
        fillColor(ubo, 24, 0xFFFFFFFF, 0.0f);
    }

    private void fillPresetCinema() {
        ubo[0] = 0.05f;   // exposure
        ubo[1] = 1.02f;   // gamma
        ubo[2] = 1.08f;   // contrast
        ubo[3] = 0.96f;   // saturation
        ubo[4] = 1.08f;   // vibrance
        ubo[5] = 0.04f;   // temp
        ubo[6] = 0.0f;    // tint
        ubo[7] = 0.22f;   // lut strength
        ubo[8] = 0.28f;   // vignette strength
        ubo[9] = 0.50f;   // vignette radius
        ubo[10] = 0.38f;  // vignette softness
        ubo[11] = 0.04f;  // chroma
        ubo[12] = 0.025f; // grain amount
        ubo[13] = 1.0f;   // grain size
        ubo[14] = 0.12f;  // sharpen
        ubo[15] = 1.0f;   // filmic tone map
        fillColor(ubo, 16, 0xFFD0E4FF, 0.12f); // cool shadows
        fillColor(ubo, 20, 0xFFFFFFFF, 0.0f);
        fillColor(ubo, 24, 0xFFFFE5CC, 0.10f); // warm highlights
    }

    private void fillPresetVibrant() {
        ubo[0] = 0.04f;   // exposure
        ubo[1] = 1.0f;    // gamma
        ubo[2] = 1.06f;   // contrast
        ubo[3] = 1.14f;   // saturation
        ubo[4] = 1.24f;   // vibrance
        ubo[5] = 0.02f;   // temp
        ubo[6] = 0.0f;    // tint
        ubo[7] = 0.0f;    // lut strength
        ubo[8] = 0.08f;   // vignette strength
        ubo[9] = 0.58f;   // vignette radius
        ubo[10] = 0.35f;  // vignette softness
        ubo[11] = 0.0f;   // chroma
        ubo[12] = 0.0f;   // grain amount
        ubo[13] = 1.0f;   // grain size
        ubo[14] = 0.18f;  // sharpen
        ubo[15] = 0.0f;   // tone map none
        fillColor(ubo, 16, 0xFFFFFFFF, 0.0f);
        fillColor(ubo, 20, 0xFFFFFFFF, 0.0f);
        fillColor(ubo, 24, 0xFFFFFFFF, 0.0f);
    }

    /** Owned glow pass kept separate from grading and independently switchable at priority 4. */
    private final class BloomPass implements PostProcessPass {
        @Override
        public boolean isActive() {
            return bloomEnabled.get() && bloomIntensity.get() > 0.0001f
                    && ErrorHandler.canRun(PostFX.this) && clientReady();
        }

        @Override
        public int getPriority() {
            return 4;
        }

        @Override
        public Phase getPhase() {
            return Phase.POST_HAND;
        }

        @Override
        public boolean render(PostProcessExecutionContext execution) {
            if (execution == null || execution.context() == null || !isActive()) return false;
            GpuTextureView src = execution.source();
            GpuTextureView dst = execution.destination();
            if (src == null || dst == null) return false;

            FullScreenRenderer.ensureInit();

            var context = execution.context();
            int w = context.width();
            int h = context.height();
            float invW = w > 0 ? 1.0f / w : 0.0f;
            float invH = h > 0 ? 1.0f / h : 0.0f;
            boolean hdrScene = HdrScene.active() && context.mainFramebuffer() == HdrScene.target();

            int argb = bloomTint.getArgb();
            float tintR = ((argb >> 16) & 0xFF) / 255.0f;
            float tintG = ((argb >> 8) & 0xFF) / 255.0f;
            float tintB = (argb & 0xFF) / 255.0f;

            BloomUniforms.update(
                    invW, invH, bloomRadius.get(), bloomThreshold.get(),
                    tintR, tintG, tintB, bloomIntensity.get(),
                    bloomSoftKnee.get(), hdrScene);

            var pipeline = hdrScene ? ScreenEffectPipelines.BLOOM_COMPOSITE_HDR : ScreenEffectPipelines.BLOOM_COMPOSITE;
            FullScreenRenderer.begin("Combatant Bloom")
                    .attachment(dst)
                    .pipeline(pipeline)
                    .uniform("BloomComposite", BloomUniforms.get())
                    .sampler("u_Texture", src, PostProcessManager.getSampler())
                    .end();
            return true;
        }
    }
}
