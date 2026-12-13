/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import combatant.client.render.engine.text.TextRole;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;

import static combatant.client.features.theme.Theme.theme;

@HudElementInfo(
        id = "xyz",
        displayName = "XYZ",
        enabledByDefault = true,
        order = 100,
        description = "hud.draggable.xyz.description")
public final class Coordinates extends DraggableHudElement implements ScriptableHudStatWidget {

    private static final Identifier COORDS_ICON = Identifier.fromNamespaceAndPath("combatant", "textures/hud/elements/coords.png");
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
    private static final float SEGMENT_GAP = 8f;
    private static final float LABEL_VALUE_GAP = 2f;
    private static final float RIGHT_PAD = 5f;
    private static final String COLOR_THEME = "Theme";
    private static final String COLOR_CUSTOM = "Custom";
    private static final String EFFECT_NONE = "None";
    private static final String EFFECT_BLUR = "Blur";

    private final ModeValue style = mode("xyz_style", "style", SimpleHudStatRenderer.COMPACT,
            new String[]{SimpleHudStatRenderer.COMPACT, SimpleHudStatRenderer.SIMPLE});
    {
        visibleWhen(environmentalEffects, () -> !isSimple());
    }
    private final ModeValue surfaceMaterial = visibleWhen(mode("coordinates_surface_material", "surface_material", HudMaterialChoice.DEFAULT, HudMaterialChoice.OPTIONS), () -> !isSimple());
    private final Minecraft mc = Minecraft.getInstance();
    private final HudGlobalConfig hud = HudGlobalConfig.get();
    private final EnumValue<NetherMode> netherMode =
            enumSetting("xyz_nether", "nether", NetherMode.ON, NetherMode.OFF, NetherMode.ON, NetherMode.ONLY_NETHER);
    private final NumberValue<Double> scale = num("xyz_scale", "scale", 1.0, 0.5, 5.0);
    private final ModeValue colorMode = mode("xyz_color_mode", "color_mode", "Theme", new String[]{COLOR_THEME, COLOR_CUSTOM});
    private final ModeValue panelStyle = visibleWhen(
            mode("xyz_panel_style", "panel_style", HudRenderUtil.PANEL_STYLE_DEFAULT, new String[]{HudRenderUtil.PANEL_STYLE_DEFAULT, HudRenderUtil.PANEL_STYLE_ACCENT,
                            HudRenderUtil.PANEL_STYLE_GRADIENT}),
            () -> !isSimple() && isThemeMode());
    private final NumberValue<Integer> themeGradientStrength = visibleWhen(
            num("xyz_theme_gradient_strength", "theme_gradient_strength", 72, 0, 100),
            () -> !isSimple() && isGradientPanelStyle());
    private final RGBColorValue iconColor = visibleWhen(colorNoAlpha("xyz_icon_color", "icon_color", "#FFFFFF"),
            () -> !isSimple() && isCustomMode());
    private final RGBColorValue labelColor = visibleWhen(colorNoAlpha("xyz_label_color", "label_color", "#9B9B9B"), this::isCustomMode);
    private final RGBColorValue valueColor = visibleWhen(colorNoAlpha("xyz_value_color", "value_color", "#FFFFFF"), this::isCustomMode);
    private final RGBColorValue extraColor = visibleWhen(colorNoAlpha("xyz_extra_color", "extra_color", "#BEBEBE"), this::isCustomMode);
    private final ModeValue bgEffect = visibleWhen(mode("xyz_bg_effect", "bg_effect", "Blur", new String[]{EFFECT_NONE, EFFECT_BLUR}), () -> !isSimple());
    private final RGBAColorValue bg = visibleWhen(color("xyz_bg", "bg", "#F7343434"),
            () -> !isSimple() && isCustomMode());
    private final RGBAColorValue bg2 = visibleWhen(color("xyz_bg_secondary", "bg_secondary", "#F7161616"),
            () -> !isSimple() && isCustomMode());
    private final BooleanValue strokeEnabled = visibleWhen(bool("xyz_stroke_enabled", "stroke_enabled", false), () -> !isSimple());
    private final RGBColorValue stroke = visibleWhen(colorNoAlpha("xyz_stroke", "stroke", "#5A5A5A"),
            () -> !isSimple() && strokeEnabled.get() && isCustomMode());
    private final NumberValue<Integer> strokeAlpha = visibleWhen(num("xyz_stroke_alpha", "stroke_alpha", 160, 0, 255),
            () -> !isSimple() && strokeEnabled.get());
    private final BooleanValue strokeGradient = visibleWhen(bool("xyz_stroke_gradient", "stroke_gradient", true),
            () -> !isSimple() && strokeEnabled.get() && isThemeMode());
    private final BooleanValue shadowEnabled = visibleWhen(bool("xyz_shadow_enabled", "shadow_enabled", true), () -> !isSimple());
    private final ModeValue shadowMode = visibleWhen(
            mode("xyz_shadow_mode", "shadow_mode", HudRenderUtil.SHADOW_MODE_BLACK, new String[]{HudRenderUtil.SHADOW_MODE_BLACK, HudRenderUtil.SHADOW_MODE_THEME}),
            () -> !isSimple() && shadowEnabled.get() && isThemeMode());
    private final NumberValue<Integer> themeShadowStrength = visibleWhen(
            num("xyz_theme_shadow_strength", "theme_shadow_strength", 100, 0, 100),
            () -> !isSimple() && isThemeShadow());
    private final NumberValue<Integer> shadowAlpha = visibleWhen(num("xyz_shadow_alpha", "shadow_alpha", 48, 0, 255),
            () -> !isSimple() && shadowEnabled.get());
    private final NumberValue<Integer> bgAlpha = visibleWhen(num("xyz_bg_alpha", "bg_alpha", 184, 0, 255),
            () -> !isSimple() && isThemeMode());
    private final NumberValue<Integer> blurAlpha = visibleWhen(num("xyz_blur_alpha", "blur_alpha", 255, 0, 255),
            () -> !isSimple() && hasEffect());
    private final EnumValue<HudTextEffects.Effect> labelEffect =
            visibleWhen(enumSetting("xyz_label_effect", "label_effect", HudTextEffects.Effect.FLOW, HudTextEffects.Effect.NONE, HudTextEffects.Effect.MIX, HudTextEffects.Effect.FLOW, HudTextEffects.Effect.PULSE, HudTextEffects.Effect.STRIPE), () -> !isSimple());
    private final NumberValue<Integer> labelEffectSpeed =
            visibleWhen(num("xyz_label_effect_speed", "label_effect_speed", 18, 1, 60),
            () -> !isSimple() && labelEffect.get() != HudTextEffects.Effect.NONE);
    private final CompactHudStatModel scriptModel = new CompactHudStatModel("xyz");
    private int uiBgPrimary;
    private int uiBgSecondary;
    private int uiStroke;
    private int uiIconColor;
    private int uiLabelColor;
    private int uiValueColor;
    private int uiExtraColor;
    private float displayXValueWidth = -1f;
    private float displayYValueWidth = -1f;
    private float displayZValueWidth = -1f;
    private float displayExtraWidth = -1f;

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
        this.y = screenH - 92f;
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
        if (mc == null || (mc.player == null && !preview)) {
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

        boolean inNether = mc != null && mc.level != null && mc.level.dimension() == Level.NETHER;
        double rawX = mc != null && mc.player != null ? mc.player.getX() : 0.0;
        double rawY = mc != null && mc.player != null ? mc.player.getY() : 0.0;
        double rawZ = mc != null && mc.player != null ? mc.player.getZ() : 0.0;
        int px = Mth.floor(rawX);
        int py = Mth.floor(rawY);
        int pz = Mth.floor(rawZ);
        boolean showNether = shouldShowNether(inNether);
        int hx = showNether ? (int) (rawX * (inNether ? 8.0 : 0.125)) : 0;
        int hz = showNether ? (int) (rawZ * (inNether ? 8.0 : 0.125)) : 0;
        String xValue = Integer.toString(px);
        String yValue = Integer.toString(py);
        String zValue = Integer.toString(pz);
        String extra = showNether ? "[" + hx + " " + hz + "]" : "";

        if (isSimple()) {
            SimpleHudStatRenderer.Size size = SimpleHudStatRenderer.render(textRenderer, x, y,
                    HudScale.scale(screenW, screenH) * scale.get().floatValue(), isThemeMode(),
                    "XYZ", xValue + ", " + yValue + ", " + zValue, extra,
                    labelColor.getArgb(), valueColor.getArgb(), extraColor.getArgb());
            width = size.width();
            height = size.height();
            scriptModel.setVisible(false);
            return;
        }
        updatePalette();

        TextRenderer fallback = textRenderer != null ? textRenderer : TextRenderer.get();
        TextRenderer tr = BuiltinFontCatalog.ONEST_REGULAR.renderer(TextRole.TECHNICAL, fallback);
        TextRenderer labelTr = BuiltinFontCatalog.ONEST_MEDIUM.renderer(TextRole.LABEL, fallback);

        float drawScale = HudScale.scale(screenW, screenH)
                * TextSizing.scaleForSize(hud.getFontSize())
                * SCALE_MULT
                * this.scale.get().floatValue();

        labelTr.begin(drawScale, true, false);
        float labelXW = (float) labelTr.getWidth("x", false);
        float labelYW = (float) labelTr.getWidth("y", false);
        float labelZW = (float) labelTr.getWidth("z", false);
        float labelH = (float) labelTr.getHeight(false);
        labelTr.end();
        tr.begin(drawScale, true, false);
        float valueXW = (float) tr.getWidth(xValue, false);
        float valueYW = (float) tr.getWidth(yValue, false);
        float valueZW = (float) tr.getWidth(zValue, false);
        float extraW = showNether ? (float) tr.getWidth(extra, false) : 0f;
        float textH = Math.max(labelH, (float) tr.getHeight(false));
        tr.end();

        float boxH = BOX_HEIGHT * drawScale;
        float iconSize = ICON_SIZE * drawScale;
        float cursorX = x + TEXT_LEFT_X * drawScale;
        float gap = SEGMENT_GAP * drawScale;
        float pairGap = LABEL_VALUE_GAP * drawScale;
        displayXValueWidth = smoothWidth(displayXValueWidth, valueXW);
        displayYValueWidth = smoothWidth(displayYValueWidth, valueYW);
        displayZValueWidth = smoothWidth(displayZValueWidth, valueZW);
        displayExtraWidth = showNether ? smoothWidth(displayExtraWidth, extraW) : 0.0f;
        float boxW = (cursorX - x)
                + labelXW + pairGap + displayXValueWidth
                + gap
                + labelYW + pairGap + displayYValueWidth
                + gap
                + labelZW + pairGap + displayZValueWidth
                + (showNether ? gap + displayExtraWidth : 0f)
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
        float textY = baseY + (boxH - textH) * 0.5f;

        int iconColor = uiIconColor;
        boolean useLabelEffect = labelEffect.get() != HudTextEffects.Effect.NONE;
        float time = useLabelEffect ? (float) (Util.getMillis() / 1000.0) : 0.0f;
        if (useLabelEffect) {
            iconColor = HudTextEffects.animatedColor(iconColor, labelEffect.get(),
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
        scriptModel.icon().texture(COORDS_ICON.toString(), iconX - baseX, iconY - baseY, iconSize, iconSize, iconColor);
        scriptModel.divider().set(dividerX - baseX, dividerY - baseY, dividerW, dividerH,
                HudRenderUtil.setAlpha(uiLabelColor, 0x52));
        scriptModel.value().set(xValue + " " + yValue + " " + zValue, "Onest", drawScale,
                cursorX - baseX, textY - baseY, boxW - (cursorX - baseX), uiValueColor);
        scriptModel.unit().hidden();
        if (showNether) {
            scriptModel.extra().set(extra, "Onest-medium", drawScale,
                    boxW - RIGHT_PAD * drawScale - displayExtraWidth, textY - baseY, displayExtraWidth, uiExtraColor);
        } else {
            scriptModel.extra().hidden();
        }
        scriptModel.animation().setLabelEffect(labelEffect.get().name(), labelEffectSpeed.get(), time)
                .setDigitAnimation(false, "", 1.0f, 0.0f);
        scriptModel.data("x", px)
                .data("y", py)
                .data("z", pz)
                .data("xText", xValue)
                .data("yText", yValue)
                .data("zText", zValue)
                .data("showNether", showNether)
                .data("netherX", hx)
                .data("netherZ", hz)
                .data("netherText", extra)
                .data("labelXW", labelXW)
                .data("labelYW", labelYW)
                .data("labelZW", labelZW)
                .data("valueXW", displayXValueWidth)
                .data("valueYW", displayYValueWidth)
                .data("valueZW", displayZValueWidth)
                .data("xyzExtraW", displayExtraWidth)
                .data("labelColor", CompactHudStatModel.colorString(uiLabelColor))
                .data("valueColor", CompactHudStatModel.colorString(uiValueColor));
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

    private boolean shouldShowNether(boolean inNether) {
        NetherMode mode = netherMode.get();
        if (mode == NetherMode.ON) return true;
        if (mode == NetherMode.ONLY_NETHER) return !inNether;
        return false;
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
            uiLabelColor = theme().textMuted();
            uiValueColor = theme().textPrimary();
            uiExtraColor = HudRenderUtil.mixColor(theme().textMuted(), theme().textPrimary(), 0.18f);
            return;
        }

        uiBgPrimary = bg.getArgb();
        uiBgSecondary = bg2.getArgb();
        uiStroke = stroke.getArgb();
        uiIconColor = iconColor.getArgb();
        uiLabelColor = labelColor.getArgb();
        uiValueColor = valueColor.getArgb();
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

    private enum NetherMode implements EnumValue.IdProvider {
        OFF("Off"),
        ON("On"),
        ONLY_NETHER("OnlyNether");

        private final String id;

        NetherMode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }
}
