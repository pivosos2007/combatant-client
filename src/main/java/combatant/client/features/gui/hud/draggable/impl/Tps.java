/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import combatant.client.config.values.*;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.features.gui.hud.HudElementInfo;
import combatant.client.features.gui.hud.HudGlobalConfig;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.HudTextEffects;
import combatant.client.features.gui.hud.draggable.DraggableHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.script.CompactHudStatModel;
import combatant.client.features.gui.hud.script.ScriptableHudStatWidget;
import combatant.client.features.gui.hud.script.ScriptedCompactHudStatRenderer;
import combatant.client.features.gui.hud.script.SimpleHudStatRenderer;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextSizing;
import combatant.client.util.player.NetworkStatsUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

import static combatant.client.features.theme.Theme.theme;

@HudElementInfo(
        id = "tps",
        displayName = "TPS",
        enabledByDefault = false,
        order = 160,
        description = "hud.draggable.tps.description")
public final class Tps extends DraggableHudElement implements ScriptableHudStatWidget {

    private static final Identifier TPS_ICON = Identifier.fromNamespaceAndPath("combatant", "textures/hud/elements/tps.png");
    private static final float SCALE_MULT = 1.53f;
    private static final float BOX_HEIGHT = 20f;
    private static final float BOX_RADIUS = 5f;
    private static final float BOX_SOFTNESS = 1.0f;
    private static final float STROKE_WIDTH = 0.55f;
    private static final float ICON_SIZE = 11f;
    private static final float ICON_X = 5f;
    private static final float DIVIDER_X = 21f;
    private static final float DIVIDER_Y = 4f;
    private static final float DIVIDER_WIDTH = 0.6f;
    private static final float TEXT_LEFT_X = 26f;
    private static final float EXTRA_GAP = 5f;
    private static final float RIGHT_PAD = 5f;
    private static final String COLOR_THEME = "Theme";
    private static final String COLOR_CUSTOM = "Custom";
    private static final String EFFECT_NONE = "None";
    private static final String EFFECT_BLUR = "Blur";

    private final ModeValue style = mode("tps_style", "style", SimpleHudStatRenderer.COMPACT,
            new String[]{SimpleHudStatRenderer.COMPACT, SimpleHudStatRenderer.SIMPLE});
    {
        visibleWhen(environmentalEffects, () -> !isSimple());
    }
    private final ModeValue surfaceMaterial = visibleWhen(mode("tps_surface_material", "surface_material", HudMaterialChoice.DEFAULT, HudMaterialChoice.OPTIONS), () -> !isSimple());
    private final Minecraft mc = Minecraft.getInstance();
    private final HudGlobalConfig hud = HudGlobalConfig.get();
    private final BooleanValue extra = bool("tps_extra", "extra", false);
    private final NumberValue<Double> scale = num("tps_scale", "scale", 1.0, 0.5, 5.0);
    private final ModeValue colorMode = mode("tps_color_mode", "color_mode", "Theme", new String[]{COLOR_THEME, COLOR_CUSTOM});
    private final ModeValue panelStyle = visibleWhen(
            mode("tps_panel_style", "panel_style", HudRenderUtil.PANEL_STYLE_DEFAULT,
                    new String[]{HudRenderUtil.PANEL_STYLE_DEFAULT, HudRenderUtil.PANEL_STYLE_ACCENT,
                            HudRenderUtil.PANEL_STYLE_GRADIENT}),
            () -> !isSimple() && isThemeMode());
    private final NumberValue<Integer> themeGradientStrength = visibleWhen(
            num("tps_theme_gradient_strength", "theme_gradient_strength", 72, 0, 100),
            () -> !isSimple() && isGradientPanelStyle());
    private final RGBColorValue iconColor = visibleWhen(colorNoAlpha("tps_icon_color", "icon_color", "#FFFFFF"),
            () -> !isSimple() && isCustomMode());
    private final RGBColorValue valueColor = visibleWhen(colorNoAlpha("tps_value_color", "value_color", "#FFFFFF"), this::isCustomMode);
    private final RGBColorValue metaColor = visibleWhen(colorNoAlpha("tps_meta_color", "meta_color", "#9B9B9B"), this::isCustomMode);
    private final RGBColorValue extraColor = visibleWhen(colorNoAlpha("tps_extra_color", "extra_color", "#BEBEBE"), this::isCustomMode);
    private final ModeValue bgEffect = visibleWhen(mode("tps_bg_effect", "bg_effect", "Blur", new String[]{EFFECT_NONE, EFFECT_BLUR}), () -> !isSimple());
    private final RGBAColorValue bg = visibleWhen(color("tps_bg", "bg", "#F7343434"),
            () -> !isSimple() && isCustomMode());
    private final RGBAColorValue bg2 = visibleWhen(color("tps_bg_secondary", "bg_secondary", "#F7161616"),
            () -> !isSimple() && isCustomMode());
    private final BooleanValue strokeEnabled = visibleWhen(bool("tps_stroke_enabled", "stroke_enabled", false), () -> !isSimple());
    private final RGBColorValue stroke = visibleWhen(colorNoAlpha("tps_stroke", "stroke", "#5A5A5A"),
            () -> !isSimple() && strokeEnabled.get() && isCustomMode());
    private final NumberValue<Integer> strokeAlpha = visibleWhen(num("tps_stroke_alpha", "stroke_alpha", 160, 0, 255),
            () -> !isSimple() && strokeEnabled.get());
    private final BooleanValue strokeGradient = visibleWhen(bool("tps_stroke_gradient", "stroke_gradient", true),
            () -> !isSimple() && strokeEnabled.get() && isThemeMode());
    private final BooleanValue shadowEnabled = visibleWhen(bool("tps_shadow_enabled", "shadow_enabled", true), () -> !isSimple());
    private final ModeValue shadowMode = visibleWhen(
            mode("tps_shadow_mode", "shadow_mode", HudRenderUtil.SHADOW_MODE_BLACK,
                    new String[]{HudRenderUtil.SHADOW_MODE_BLACK, HudRenderUtil.SHADOW_MODE_THEME}),
            () -> !isSimple() && shadowEnabled.get() && isThemeMode());
    private final NumberValue<Integer> themeShadowStrength = visibleWhen(
            num("tps_theme_shadow_strength", "theme_shadow_strength", 100, 0, 100),
            () -> !isSimple() && isThemeShadow());
    private final NumberValue<Integer> shadowAlpha = visibleWhen(num("tps_shadow_alpha", "shadow_alpha", 48, 0, 255),
            () -> !isSimple() && shadowEnabled.get());
    private final NumberValue<Integer> bgAlpha = visibleWhen(num("tps_bg_alpha", "bg_alpha", 133, 0, 255),
            () -> !isSimple() && isThemeMode());
    private final NumberValue<Integer> blurAlpha = visibleWhen(num("tps_blur_alpha", "blur_alpha", 255, 0, 255),
            () -> !isSimple() && hasEffect());
    private final EnumValue<HudTextEffects.Effect> labelEffect =
            visibleWhen(enumSetting("tps_label_effect", "label_effect", HudTextEffects.Effect.NONE,
                    HudTextEffects.Effect.NONE, HudTextEffects.Effect.MIX, HudTextEffects.Effect.FLOW,
                    HudTextEffects.Effect.PULSE, HudTextEffects.Effect.STRIPE), () -> !isSimple());
    private final NumberValue<Integer> labelEffectSpeed =
            visibleWhen(num("tps_label_effect_speed", "label_effect_speed", 18, 1, 60),
            () -> !isSimple() && labelEffect.get() != HudTextEffects.Effect.NONE);
    private final CompactHudStatModel scriptModel = new CompactHudStatModel("tps");
    private final StringBuilder tpsBuilder = new StringBuilder(16);
    private final StringBuilder extraBuilder = new StringBuilder(16);
    private int lastTpsTenth = Integer.MIN_VALUE;
    private int lastExtraHundredth = Integer.MIN_VALUE;
    private boolean lastExtra;
    private String cachedValue = "20.0";
    private String cachedExtra = "";
    private float displayValueWidth = -1f;
    private float displayExtraWidth = -1f;
    private int uiBgPrimary;
    private int uiBgSecondary;
    private int uiStroke;
    private int uiIconColor;
    private int uiValueColor;
    private int uiMetaColor;
    private int uiExtraColor;

    private static void appendOneDecimal(StringBuilder sb, int tenth) {
        if (tenth < 0) {
            sb.append('-');
            tenth = -tenth;
        }
        int intPart = tenth / 10;
        int frac = tenth - intPart * 10;
        sb.append(intPart).append('.').append((char) ('0' + frac));
    }

    private static void appendTwoDecimals(StringBuilder sb, int hundredth) {
        if (hundredth < 0) {
            sb.append('-');
            hundredth = -hundredth;
        }
        int intPart = hundredth / 100;
        int frac = hundredth - intPart * 100;
        sb.append(intPart)
                .append('.')
                .append((char) ('0' + (frac / 10)))
                .append((char) ('0' + (frac % 10)));
    }

    private static float smoothWidth(float current, float target) {
        if (current < 0.0f) return target;
        if (target >= current) return target;
        float next = ScalarInterpolation.stepByRateIeee(current, target, FastFps.frameTiming().frameDeltaSeconds(), 12.0f);
        return ScalarInterpolation.snapWithinIeee(next, target, 0.25f);
    }

    private boolean isSimple() {
        return SimpleHudStatRenderer.SIMPLE.equals(style.get());
    }

    @Override
    public boolean environmentalEffectsEnabled() {
        return !isSimple() && super.environmentalEffectsEnabled();
    }

    @Override
    public void collectRenderPrewarm(RenderPrewarmCollectEvent event) {
        super.collectRenderPrewarm(event);
        if (!isSimple()) HudMaterialChoice.collectPrewarm(event, surfaceMaterial.get());
    }

    @Override
    public void applyDefaultPosition(int screenW, int screenH) {
        this.x = 16f;
        this.y = 60f;
    }

    @Override
    public boolean usesEngineRenderer() {
        return true;
    }

    @Override
    public void renderEngine(UiDrawContext renderer,
                             TextRenderer textRenderer,
                             GuiGraphicsExtractor ctx,
                             float tickDelta,
                             int screenW,
                             int screenH) {
        boolean preview = DraggableHudElementRegistry.isForceVisible();
        if (mc == null && !preview) {
            width = 0f;
            height = 0f;
            scriptModel.setVisible(false);
            return;
        }
        if (!preview && !isEnabled()) {
            width = 0f;
            height = 0f;
            scriptModel.setVisible(false);
            return;
        }

        float tps = NetworkStatsUtil.getTps(mc);
        boolean showExtra = extra.get();
        float clientTps = showExtra ? NetworkStatsUtil.getClientTps(mc) : 0f;
        updateTpsStrings(tps, clientTps, showExtra);
        if (isSimple()) {
            SimpleHudStatRenderer.Size size = SimpleHudStatRenderer.render(textRenderer, x, y,
                    HudScale.scale(screenW, screenH) * scale.get().floatValue(), isThemeMode(),
                    "TPS", cachedValue, cachedExtra,
                    metaColor.getArgb(), valueColor.getArgb(), extraColor.getArgb());
            width = size.width();
            height = size.height();
            scriptModel.setVisible(false);
            return;
        }
        updatePalette();

        TextRenderer fallback = textRenderer != null ? textRenderer : TextRenderer.get();
        TextRenderer valueRenderer = BuiltinFontCatalog.ONEST_REGULAR.renderer(fallback);
        TextRenderer metaRenderer = BuiltinFontCatalog.ONEST_MEDIUM.renderer(valueRenderer);

        float drawScale = HudScale.scale(screenW, screenH)
                * TextSizing.scaleForSize(hud.getFontSize())
                * SCALE_MULT
                * scale.get().floatValue();

        float fontSize = TextSizing.sizeForScale(drawScale);
        valueRenderer.beginSize(fontSize, true, false);
        float valueW = (float) valueRenderer.getWidth(cachedValue, false);
        float valueH = (float) valueRenderer.getHeight(false);
        valueRenderer.end();

        metaRenderer.beginSize(fontSize, true, false);
        float unitW = (float) metaRenderer.getWidth("TPS", false);
        float unitH = (float) metaRenderer.getHeight(false);
        float extraW = showExtra ? (float) metaRenderer.getWidth(cachedExtra, false) : 0f;
        metaRenderer.end();

        float boxH = BOX_HEIGHT * drawScale;
        float iconSize = ICON_SIZE * drawScale;
        float valueX = x + TEXT_LEFT_X * drawScale;
        float unitGap = CompactHudStatModel.valueUnitGap(drawScale);
        float extraGap = EXTRA_GAP * drawScale;
        displayValueWidth = smoothWidth(displayValueWidth, valueW);
        displayExtraWidth = showExtra ? smoothWidth(displayExtraWidth, extraW) : 0.0f;
        float boxW = (valueX - x)
                + displayValueWidth
                + unitGap
                + unitW
                + (showExtra ? extraGap + displayExtraWidth : 0f)
                + RIGHT_PAD * drawScale;
        width = boxW;
        height = boxH;

        float baseX = x;
        float baseY = y;
        float iconX = baseX + ICON_X * drawScale;
        float iconY = baseY + (boxH - iconSize) * 0.5f;
        float dividerX = baseX + DIVIDER_X * drawScale;
        float dividerY = baseY + DIVIDER_Y * drawScale;
        float dividerW = Math.max(0.5f, DIVIDER_WIDTH * drawScale);
        float dividerH = Math.max(0.5f, boxH - 2f * DIVIDER_Y * drawScale);
        float textY = baseY + (boxH - Math.max(valueH, unitH)) * 0.5f;
        float unitX = valueX + displayValueWidth + unitGap;
        float extraX = unitX + unitW + extraGap;

        int resolvedIconColor = uiIconColor;
        boolean useLabelEffect = labelEffect.get() != HudTextEffects.Effect.NONE;
        float time = useLabelEffect ? (float) (Util.getMillis() / 1000.0) : 0.0f;
        if (useLabelEffect) {
            resolvedIconColor = HudTextEffects.animatedColor(resolvedIconColor, labelEffect.get(),
                    labelEffectSpeed.get(), time, 0.0f);
        }

        float radius = BOX_RADIUS * drawScale;
        if (shadowEnabled.get()) {
            HudRenderUtil.drawHudShadow(
                    renderer, baseX, baseY, boxW, boxH, radius, drawScale,
                    isThemeShadow(), shadowAlpha.get(), 1.0f,
                    themeShadowStrength.get() / 100.0f
            );
        }

        scriptModel.setVisible(true);
        scriptModel.setRoot(baseX, baseY, boxW, boxH, radius, drawScale);
        scriptModel.background().set(bgEffect.get(), isThemeMode(), blurAlpha.get() / 255.0f,
                uiBgPrimary, uiBgSecondary, uiStroke, Math.max(0.5f, STROKE_WIDTH * drawScale), BOX_SOFTNESS)
                .setStrokeControls(
                        strokeEnabled.get(), strokeAlpha.get() / 255.0f,
                        isThemeMode() && strokeGradient.get(),
                        resolveStrokeGradientStart(), resolveStrokeGradientEnd()
                ).setMaterial(HudMaterialChoice.shaderMode(surfaceMaterial.get()));
        scriptModel.icon().texture(TPS_ICON.toString(), iconX - baseX, iconY - baseY, iconSize, iconSize, resolvedIconColor);
        scriptModel.divider().set(dividerX - baseX, dividerY - baseY, dividerW, dividerH,
                HudRenderUtil.setAlpha(uiMetaColor, 0x52));
        scriptModel.value().set(cachedValue, "Onest", drawScale, valueX - baseX, textY - baseY, displayValueWidth, uiValueColor);
        scriptModel.unit().set("TPS", "Onest-medium", drawScale, unitX - baseX, textY - baseY, unitW, uiMetaColor);
        if (showExtra) {
            scriptModel.extra().set(cachedExtra, "Onest-medium", drawScale, extraX - baseX, textY - baseY, displayExtraWidth, uiExtraColor);
        } else {
            scriptModel.extra().hidden();
        }
        scriptModel.animation().setLabelEffect(labelEffect.get().name(), labelEffectSpeed.get(), time)
                .setDigitAnimation(false, "", 1.0f, 0.0f);
        scriptModel.data("tps", tps)
                .data("clientTps", clientTps)
                .data("showExtra", showExtra)
                .data("valueText", cachedValue)
                .data("unitText", "TPS")
                .data("extraText", cachedExtra);
        scriptModel.data("shadowControlled", true);
        ScriptedCompactHudStatRenderer.INSTANCE.render(scriptModel, renderer, fallback, ctx, tickDelta);
    }

    @Override
    public boolean supportsWidgetAnchoring() {
        return true;
    }

    @Override
    public CompactHudStatModel compactStatModel() {
        return scriptModel;
    }

    private void updateTpsStrings(float tps, float extraTps, boolean extraEnabled) {
        int tenth = Math.round(tps * 10f);
        int hundredth = Math.round(extraTps * 100f);
        if (extraEnabled == lastExtra
                && tenth == lastTpsTenth
                && (!extraEnabled || hundredth == lastExtraHundredth)) {
            return;
        }

        lastExtra = extraEnabled;
        lastTpsTenth = tenth;
        lastExtraHundredth = hundredth;

        tpsBuilder.setLength(0);
        appendOneDecimal(tpsBuilder, tenth);
        cachedValue = tpsBuilder.toString();

        if (extraEnabled) {
            extraBuilder.setLength(0);
            extraBuilder.append('[');
            appendTwoDecimals(extraBuilder, hundredth);
            extraBuilder.append(']');
            cachedExtra = extraBuilder.toString();
        } else {
            cachedExtra = "";
        }
    }

    private void updatePalette() {
        if (isThemeMode()) {
            int panelAlpha = bgAlpha.get();
            uiBgPrimary = HudRenderUtil.setAlpha(theme().windowBg(), panelAlpha);
            uiBgSecondary = HudRenderUtil.setAlpha(
                    HudRenderUtil.mixColor(theme().surface(), theme().windowHeader(), 0.35f),
                    panelAlpha
            );
            if (isAccentPanelStyle()) {
                uiBgPrimary = HudRenderUtil.accentSurface(uiBgPrimary, 0.20f);
                uiBgSecondary = HudRenderUtil.accentSurface(uiBgSecondary, 0.28f);
            } else if (isGradientPanelStyle()) {
                float strength = themeGradientStrength.get() / 100.0f;
                HudRenderUtil.ThemeGradient gradient = HudRenderUtil.themePanelGradient(255);
                uiBgPrimary = HudRenderUtil.gradientSurface(uiBgPrimary, gradient.start(), strength);
                uiBgSecondary = HudRenderUtil.gradientSurface(uiBgSecondary, gradient.end(), strength);
            }
            uiStroke = HudRenderUtil.setAlpha(
                    HudRenderUtil.mixColor(theme().windowStroke(), theme().strokeSoft(), 0.4f),
                    Math.min(panelAlpha, 190)
            );
            uiIconColor = theme().textPrimary();
            uiValueColor = theme().textPrimary();
            uiMetaColor = theme().textMuted();
            uiExtraColor = HudRenderUtil.mixColor(theme().textMuted(), theme().textPrimary(), 0.18f);
            return;
        }

        uiBgPrimary = bg.getArgb();
        uiBgSecondary = bg2.getArgb();
        uiStroke = stroke.getArgb();
        uiIconColor = iconColor.getArgb();
        uiValueColor = valueColor.getArgb();
        uiMetaColor = metaColor.getArgb();
        uiExtraColor = extraColor.getArgb();
    }

    private boolean isThemeMode() {
        return COLOR_THEME.equals(colorMode.get());
    }

    private boolean isAccentPanelStyle() {
        return isThemeMode() && HudRenderUtil.PANEL_STYLE_ACCENT.equals(panelStyle.get());
    }

    private boolean isGradientPanelStyle() {
        return isThemeMode() && HudRenderUtil.PANEL_STYLE_GRADIENT.equals(panelStyle.get());
    }

    private boolean isThemeShadow() {
        return shadowEnabled.get() && isThemeMode()
                && HudRenderUtil.SHADOW_MODE_THEME.equals(shadowMode.get());
    }

    private int resolveStrokeGradientStart() {
        if (!isThemeMode()) return stroke.getArgb();
        return HudRenderUtil.themeAccentGradient(255).start();
    }

    private int resolveStrokeGradientEnd() {
        if (!isThemeMode()) return stroke.getArgb();
        return HudRenderUtil.themeAccentGradient(255).end();
    }

    private boolean isCustomMode() {
        return COLOR_CUSTOM.equals(colorMode.get());
    }


    private boolean hasEffect() {
        return !EFFECT_NONE.equals(bgEffect.get());
    }
}
