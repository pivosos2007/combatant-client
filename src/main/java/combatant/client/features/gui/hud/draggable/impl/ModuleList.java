/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import combatant.client.config.ConfigValueAliasProvider;
import combatant.client.config.SettingDef;
import combatant.client.config.common.CommonSettingSchemas;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.features.gui.hud.HudElementRegister;
import combatant.client.features.gui.hud.HudGlobalConfig;
import combatant.client.features.gui.hud.HudAnchorX;
import combatant.client.features.gui.hud.HudAnchorY;
import combatant.client.features.gui.hud.WidgetAnchorSide;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.draggable.DraggableHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleListInfoResolver;
import combatant.client.features.module.ModuleManager;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.Fonts;
import combatant.client.features.theme.Themes;
import net.minecraft.client.multiplayer.ClientLevel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;

import static combatant.client.features.theme.Theme.theme;

@HudElementRegister(order = 10)
public final class ModuleList extends DraggableHudElement implements ConfigValueAliasProvider {

    private static final float BASE_LINE_H = 9f;
    private static final float BASE_TEXT_Y = 3f;
    private static final float BASE_TEXT_X = 3f;
    private static final float BASE_TEXT_X_REV = 2f;
    private static final float BASE_STRING_PAD = 3f;
    private static final float BASE_DETAIL_GAP = 3.1f;
    private static final float BASE_BRACKET_INSET = 0.85f;
    private static final float BASE_RECT_EXTRA = 1f;
    private static final float BASE_RADIUS = 2f;
    private static final float BASE_SOFTNESS = 0.55f;
    private final Minecraft mc = Minecraft.getInstance();
    private final HudGlobalConfig hud = HudGlobalConfig.get();
    private final NumberValue<Double> scaleValue =
            new NumberValue<>("module_list_scale", 3.67, 0.5, 5.0);
    private final EnumValue<ColorMode> colorMode =
            new EnumValue<>("module_list_color_mode", ColorMode.THEME, ColorMode.THEME, ColorMode.CUSTOM);
    private final EnumValue<BgEffect> bgEffect =
            new EnumValue<>("module_list_bg_effect", BgEffect.BLUR, BgEffect.NONE, BgEffect.BLUR);
    private final NumberValue<Integer> bgAlpha =
            new NumberValue<>("module_list_bg_alpha", 226, 0, 255);
    private final NumberValue<Integer> blurAlpha =
            new NumberValue<>("module_list_blur_alpha", 255, 0, 255);
    private final RGBAColorValue bgTopColor =
            new RGBAColorValue("module_list_bg", "#FF444242");
    private final RGBAColorValue bgBottomColor =
            new RGBAColorValue("module_list_bg_secondary", "#22000000");
    private final RGBColorValue textTopColor =
            new RGBColorValue("module_list_text", "RNB#E87171");
    private final RGBColorValue textBottomColor =
            new RGBColorValue("module_list_text_secondary", "#93118C");
    // Detail colors belong to ModuleList; source modules expose only text.
    private final EnumValue<InfoColorMode> infoColorMode =
            new EnumValue<>("module_list_info_color_mode",
                    InfoColorMode.AUTO, InfoColorMode.AUTO, InfoColorMode.CUSTOM);
    private final RGBColorValue infoTopColor =
            new RGBColorValue("module_list_info_primary", "#E1E8F0");
    private final RGBColorValue infoBottomColor =
            new RGBColorValue("module_list_info_secondary", "#B3C0D0");
    private final EnumValue<AnimatedRenderColors.Mode> textGradientMode =
            new EnumValue<>("module_list_text_gradient_mode",
                    AnimatedRenderColors.Mode.THEME,
                    AnimatedRenderColors.Mode.STATIC,
                    AnimatedRenderColors.Mode.RAINBOW,
                    AnimatedRenderColors.Mode.LIGHT_RAINBOW,
                    AnimatedRenderColors.Mode.SKY,
                    AnimatedRenderColors.Mode.FADE,
                    AnimatedRenderColors.Mode.DOUBLE_COLOR,
                    AnimatedRenderColors.Mode.ANALOGOUS,
                    AnimatedRenderColors.Mode.THEME);
    private final NumberValue<Integer> textGradientSpeed =
            new NumberValue<>("module_list_text_gradient_speed", 18, 2, 54);
    private final EnumValue<TextEffect> textEffect =
            new EnumValue<>("module_list_text_effect", TextEffect.NONE, TextEffect.NONE, TextEffect.SHIMMER);
    private final NumberValue<Integer> textEffectSpeed =
            new NumberValue<>("module_list_text_effect_speed", 30, 1, 60);
    private final List<Row> rows = new ArrayList<>();
    private final Map<Object, Row> rowIndex = new IdentityHashMap<>();
    private final Object previewKey = new Object();
    private float renderX;
    private float renderY;
    private float cachedTextScale = -1f;
    private int cachedScreenWidth = -1;
    private int cachedScreenHeight = -1;
    private long cachedFontGeneration = -1L;
    private TextRenderer cachedRenderer;
    private ClientLevel lastLevel;
    private boolean lastPreview;
    private long lastFrame = -1L;
    private long waveElapsed;
    private double wavePhase;
    private long nextOrder;

    public ModuleList() {
        super("module_list", "ModuleList", "hud.draggable.module_list.description", false);
    }

    @Override
    public List<String> getLegacyValueNames(String currentValueName) {
        if (currentValueName == null) {
            return List.of();
        }
        if (currentValueName.startsWith("module_list_")) {
            return List.of("active_modules_" + currentValueName.substring("module_list_".length()));
        }
        return List.of();
    }

    private final ModeValue surfaceMaterial = HudMaterialChoice.setting("module_list");

    @Override
    public void collectRenderPrewarm(RenderPrewarmCollectEvent event) {
        super.collectRenderPrewarm(event);
        HudMaterialChoice.collectPrewarm(event, surfaceMaterial.get());
    }

    @Override
    protected void defineSettings(List<SettingDef> defs) {
        defs.add(SettingDef.mode(surfaceMaterial).common(CommonSettingSchemas.HUD_SURFACE_MATERIAL));
        defs.add(SettingDef.number(scaleValue));
        defs.add(SettingDef.mode(colorMode));
        defs.add(SettingDef.mode(bgEffect));
        defs.add(SettingDef.number(bgAlpha).visibleWhen(this::isThemeMode));
        defs.add(SettingDef.number(blurAlpha).visibleWhen(this::isBlurEffect));
        defs.add(SettingDef.color(bgTopColor).visibleWhen(this::isCustomMode));
        defs.add(SettingDef.color(bgBottomColor).visibleWhen(this::isCustomMode));
        defs.add(SettingDef.colorNoAlpha(textTopColor).visibleWhen(this::isCustomMode));
        defs.add(SettingDef.colorNoAlpha(textBottomColor).visibleWhen(this::isCustomMode));
        defs.add(SettingDef.mode(infoColorMode).common(CommonSettingSchemas.MODULE_LIST_INFO_COLOR_MODE.commonI18nKey()));
        defs.add(SettingDef.colorNoAlpha(infoTopColor).common(CommonSettingSchemas.MODULE_LIST_INFO_PRIMARY.commonI18nKey()).visibleWhen(this::isCustomInfoColors));
        defs.add(SettingDef.colorNoAlpha(infoBottomColor).common(CommonSettingSchemas.MODULE_LIST_INFO_SECONDARY.commonI18nKey()).visibleWhen(this::isCustomInfoColors));
        defs.add(SettingDef.mode(textGradientMode));
        defs.add(SettingDef.number(textGradientSpeed).visibleWhen(this::hasAnimatedTextGradient));
        defs.add(SettingDef.mode(textEffect));
        defs.add(SettingDef.number(textEffectSpeed).visibleWhen(() -> textEffect.get() != TextEffect.NONE));
    }

    @Override
    public void applyDefaultPosition(int screenW, int screenH) {
        this.x = screenW - 80f;
        this.y = 20f;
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
        boolean editorPreview = DraggableHudElementRegistry.isForceVisible();
        if ((!isEnabled() && !editorPreview) || mc == null || (mc.player == null && !editorPreview)) {
            resetRows();
            return;
        }

        long now = Util.getMillis();
        boolean resumed = lastFrame < 0L || now - lastFrame > 500L
                || now < lastFrame || lastLevel != mc.level || lastPreview != editorPreview;
        long delta = resumed ? 0L : now - lastFrame;
        if (resumed) {
            rows.clear();
            rowIndex.clear();
            nextOrder = 0L;
        }
        lastFrame = now;
        lastLevel = mc.level;
        lastPreview = editorPreview;
        waveElapsed += delta;
        wavePhase = ModuleListMotion.advanceWave(wavePhase, delta, textGradientSpeed.get());

        TextRenderer listRenderer = BuiltinFontCatalog.COMFORTAA_SEMIBOLD.renderer(
                BuiltinFontCatalog.COMFORTAA.renderer(TextRenderer.get()));
        if (listRenderer == null) listRenderer = textRenderer;
        if (listRenderer == null) return;

        float baseScale = HudScale.scale(screenW, screenH) * scaleValue.get().floatValue();
        float lineH = BASE_LINE_H * baseScale;
        float textOffsetY = BASE_TEXT_Y * baseScale;
        float textOffsetX = BASE_TEXT_X * baseScale;
        float textOffsetXRev = BASE_TEXT_X_REV * baseScale;
        float stringPad = BASE_STRING_PAD * baseScale;
        float detailGap = BASE_DETAIL_GAP * baseScale;
        float bracketInset = BASE_BRACKET_INSET * baseScale;
        float rectExtra = BASE_RECT_EXTRA * baseScale;
        float radius = BASE_RADIUS * baseScale;
        float softness = BASE_SOFTNESS * baseScale;

        float fontHeight = Math.max(1.0f, (float) listRenderer.getHeight(false));
        float targetTextHeight = Math.max(4.4f * baseScale, lineH - 4.2f * baseScale);
        float textScale = Math.max(0.2f, targetTextHeight / fontHeight);
        long fontGeneration = Fonts.generation();
        boolean metricsChanged = cachedTextScale != textScale || cachedScreenWidth != screenW
                || cachedScreenHeight != screenH || cachedFontGeneration != fontGeneration
                || cachedRenderer != listRenderer;
        cachedTextScale = textScale;
        cachedScreenWidth = screenW;
        cachedScreenHeight = screenH;
        cachedFontGeneration = fontGeneration;
        cachedRenderer = listRenderer;

        for (Row row : rows) row.active = false;
        boolean any = false;
        for (Module module : ModuleManager.getModules()) {
            if (module == null || !module.isEnabled() || !module.isShownInModuleList()) continue;
            observe(module, module.getDisplayName(), ModuleListInfoResolver.query(module));
            any = true;
        }
        if (!any && editorPreview) {
            int count = 0;
            for (Module module : ModuleManager.getModules()) {
                if (module == null || !module.isShownInModuleList()) continue;
                String label = module.getDisplayName();
                if (label == null || label.isBlank()) continue;
                observe(module, label, null);
                if (++count >= 3) break;
            }
            if (count == 0) observe(previewKey, getTitle(), null);
        }

        boolean measuring = false;
        try {
            for (Row row : rows) {
                if (row.active || row.measured) {
                    if (metricsChanged || !row.measured || !Objects.equals(row.label, row.pendingLabel)
                            || !Objects.equals(row.rawDetail, row.pendingDetail)) {
                        if (!measuring) {
                            listRenderer.begin(textScale, false, false);
                            measuring = true;
                        }
                        measure(row, listRenderer, screenW, baseScale, detailGap, bracketInset, stringPad, rectExtra);
                        if (!row.measured || metricsChanged) row.widthMotion.snap(row.naturalWidth, now);
                        else row.widthMotion.retarget(row.naturalWidth, now, ModuleListMotion.WIDTH_MS);
                        row.measured = true;
                    }
                }
                if (resumed || editorPreview && !row.initialized) {
                    row.reveal.snap(row.active ? 1f : 0f, now);
                } else {
                    row.reveal.retarget(row.active ? 1f : 0f, now,
                            row.active ? ModuleListMotion.ENTER_MS : ModuleListMotion.EXIT_MS);
                }
                row.initialized = true;
                row.progress = row.reveal.sample(now);
                row.w = Math.min(screenW, row.widthMotion.sample(now) * (0.82f + 0.18f * row.progress));
                row.h = lineH * row.progress;
            }
        } finally {
            if (measuring) listRenderer.end();
        }
        rows.removeIf(row -> {
            if (row.active || row.progress > 0f) return false;
            rowIndex.remove(row.key);
            return true;
        });
        if (rows.isEmpty()) {
            width = height = 0f;
            return;
        }
        float previousPacked = 0f;
        for (Row row : rows) {
            row.previousPacked = previousPacked;
            previousPacked += row.h;
        }
        rows.sort(Comparator.comparingDouble((Row row) -> row.naturalWidth).reversed()
                .thenComparingLong(row -> row.order));

        boolean reverse = getAnchorX() == HudAnchorX.RIGHT
                || getAnchorX() == HudAnchorX.FREE && x + width * 0.5f > screenW * 0.5f;
        boolean bottom = getAnchorY() == HudAnchorY.BOTTOM;
        float packed = 0f;
        float maxWidth = 0f;
        float listHeight = 0f;
        for (Row row : rows) {
            if (!row.positioned || metricsChanged || resumed) row.reorder.snap(0f, now);
            else ModuleListMotion.reorder(row.reorder, row.previousPacked, packed, now);
            row.offset = Math.max(0f, packed + row.reorder.sample(now));
            row.positioned = true;
            if (row.progress > 0f) {
                maxWidth = Math.max(maxWidth, row.w);
                listHeight = Math.max(listHeight, row.offset + row.h);
            }
            packed += row.h;
        }
        if (maxWidth <= 0f || listHeight <= 0f) {
            width = height = 0f;
            return;
        }
        // Registry resolves anchors using the previous frame's bounds.
        if (getParentId() == null || getParentSide() == WidgetAnchorSide.NONE) {
            if (getAnchorX() == HudAnchorX.RIGHT) x += width - maxWidth;
            else if (getAnchorX() == HudAnchorX.CENTER) x += (width - maxWidth) * 0.5f;
            if (bottom) y += height - listHeight;
            else if (getAnchorY() == HudAnchorY.CENTER) y += (height - listHeight) * 0.5f;
        } else {
            if (getParentSide() == WidgetAnchorSide.LEFT) x += width - maxWidth;
            if (getParentSide() == WidgetAnchorSide.TOP) y += height - listHeight;
        }
        renderX = Math.max(0f, Math.min(x, screenW - maxWidth));
        renderY = Math.max(0f, Math.min(y, screenH - listHeight));
        x = renderX;
        y = renderY;
        width = maxWidth;
        height = listHeight;
        float drawBaseX = reverse ? renderX + width : renderX;

        Themes.Theme currentTheme = theme();
        ModuleListMotion.Palette palette = new ModuleListMotion.Palette(currentTheme.windowBg(),
                currentTheme.windowHeader(), currentTheme.accent(), currentTheme.accentSoft());
        boolean themeMode = isThemeMode();
        boolean blur = isBlurEffect();
        boolean shimmer = textEffect.get() == TextEffect.SHIMMER;
        boolean topRainbow = !themeMode && textTopColor.isRainbow();
        boolean bottomRainbow = !themeMode && textBottomColor.isRainbow();
        AnimatedRenderColors.Mode gradientMode = textGradientMode.get();
        int gradientSpeed = hasAnimatedTextGradient() ? textGradientSpeed.get() : Math.max(1, textEffectSpeed.get());
        float time = waveElapsed / 1000f;
        float blurQuality = hud != null ? hud.getBlurRadius() : 12.0f;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            row.x = reverse ? drawBaseX - row.w : drawBaseX;
            row.y = renderY + (bottom ? height - row.offset - row.h : row.offset);
            row.palette = row.colors.update(palette, now, bottom ? rows.size() - i - 1 : i);
            float wave = ModuleListMotion.wave(row.y + row.h * 0.5f - renderY, baseScale, wavePhase);
            row.waveSecondary = ModuleListMotion.secondary(row.palette.accent(), row.palette.soft());
            row.accent = HudRenderUtil.mixColor(row.palette.accent(), row.waveSecondary, wave);
            int bgTop = themeMode ? HudRenderUtil.setAlpha(HudRenderUtil.mixColor(row.palette.background(), 0xFF000000, 0.38f), bgAlpha.get()) : bgTopColor.getArgb();
            int bgBottom = themeMode ? HudRenderUtil.setAlpha(HudRenderUtil.mixColor(row.palette.header(), 0xFF000000, 0.48f), bgAlpha.get()) : bgBottomColor.getArgb();
            float tint = 0.03f + 0.07f * wave;
            row.fillTop = themeMode ? HudRenderUtil.mixRgb(bgTop, row.accent, tint) : bgTop;
            row.fillBottom = themeMode ? HudRenderUtil.mixRgb(bgBottom, row.accent, tint) : bgBottom;
            row.gradientTop = themeMode ? HudRenderUtil.mixColor(row.palette.soft(), row.palette.accent(), 0.18f)
                    : resolveCustomGradient(textTopColor);
            row.gradientBottom = themeMode ? row.palette.accent() : resolveCustomGradient(textBottomColor);
        }

        boolean autoBatch = !CombatantRenderSystem.ui().batcher().isActive();
        if (autoBatch) renderer.beginLayer();
        try {
            if (blur) {
                renderer.submit(UiBlurComponent.blurComposite(composite -> {
                    for (Row row : rows) {
                        if (!row.drawable()) continue;
                        int tint = HudRenderUtil.mixColor(row.fillTop, row.fillBottom, 0.5f) & 0x00FFFFFF;
                        composite.roundedRect(row.x, row.y, row.w, row.h, Math.min(radius, Math.min(row.w, row.h) * 0.5f),
                                blurQuality, 1.0f, blurAlpha.get() / 255f * row.progress, tint);
                    }
                }));
            }
            double oldOpacity = renderer.colorOpacity();
            try {
                for (Row row : rows) {
                    if (!row.drawable()) continue;
                    renderer.colorOpacity(oldOpacity * row.progress);
                    int drawTop = blur ? HudRenderUtil.scaleAlpha(row.fillTop, 0.42f) : row.fillTop;
                    int drawBottom = blur ? HudRenderUtil.scaleAlpha(row.fillBottom, 0.42f) : row.fillBottom;
                    float rowRadius = Math.min(radius, Math.min(row.w, row.h) * 0.5f);
                    if (!HudMaterialChoice.draw(renderer, surfaceMaterial.get(), row.x, row.y,
                            row.w, row.h, rowRadius, drawTop, drawBottom,
                            themeMode || gradientMode == AnimatedRenderColors.Mode.THEME ? row.accent : row.palette.accent())) {
                        renderer.submit(UiBoxComponent.roundedRectGradientQuad(row.x, row.y, row.w, row.h,
                                rowRadius, softness, drawTop, drawTop, drawBottom, drawBottom));
                    }
                    HudMaterialChoice.drawDefaultClimate(renderer, surfaceMaterial.get(), row.x, row.y,
                            row.w, row.h, rowRadius);
                }
            } finally {
                renderer.colorOpacity(oldOpacity);
            }
        } finally {
            if (autoBatch) renderer.endLayer();
        }

        float activeTextScale = -1f;
        try {
            for (Row row : rows) {
                if (!row.drawable()) continue;
                float fit = ModuleListMotion.fit(row.w, row.naturalWidth, row.h, lineH);
                if (fit < 0.12f) continue;
                float rowScale = textScale * fit;
                if (Float.compare(activeTextScale, rowScale) != 0) {
                    if (activeTextScale >= 0f) listRenderer.end();
                    activeTextScale = -1f;
                    listRenderer.begin(rowScale, false, false);
                    activeTextScale = rowScale;
                }
                float textHeight = (float) listRenderer.getHeight(false);
                float textX = reverse ? row.x + row.w - (row.textWidth + stringPad + rectExtra - textOffsetXRev) * fit
                        : row.x + textOffsetX * fit;
                float textY = row.y + textOffsetY * fit + (row.h - textHeight - textOffsetY * fit) * 0.08f;
                listRenderer.renderQuadGradient(row.label, textX, textY, (idx, cp, x0, y0, x1, y1, out) -> {
                    if (gradientMode == AnimatedRenderColors.Mode.THEME) {
                        int top = waveColor(row, (float) y0, baseScale);
                        int bottomColor = waveColor(row, (float) y1, baseScale);
                        if (!themeMode) {
                            AnimatedRenderColors.moduleListBlockGlyphGradient(row.gradientTop, row.gradientBottom,
                                    AnimatedRenderColors.Mode.STATIC, gradientSpeed, y0, y1, renderY, renderY + height,
                                    idx, time, topRainbow, bottomRainbow, false, out);
                            top = HudRenderUtil.mixColor(out[0], top, 0.86f);
                            bottomColor = HudRenderUtil.mixColor(out[1], bottomColor, 0.86f);
                        }
                        if (shimmer) {
                            AnimatedRenderColors.moduleListBlockGlyphGradient(top, bottomColor,
                                    AnimatedRenderColors.Mode.STATIC, textEffectSpeed.get(), y0, y1, y0, y1,
                                    idx, time, false, false, true, out);
                        } else {
                            out[0] = out[3] = top;
                            out[1] = out[2] = bottomColor;
                        }
                    } else {
                        AnimatedRenderColors.moduleListBlockGlyphGradient(row.gradientTop, row.gradientBottom,
                                gradientMode, gradientSpeed, y0, y1, renderY, renderY + height, idx, time,
                                topRainbow, bottomRainbow, shimmer, out);
                    }
                    for (int i = 0; i < 4; i++) out[i] = HudRenderUtil.scaleAlpha(out[i], row.progress);
                }, false);

                if (row.detail != null) {
                    int infoBaseTop = gradientMode == AnimatedRenderColors.Mode.THEME ? row.accent : row.gradientTop;
                    int infoBaseBottom = gradientMode == AnimatedRenderColors.Mode.THEME ? row.accent : row.gradientBottom;
                    int infoTop = isCustomInfoColors() ? infoTopColor.getArgb()
                            : HudRenderUtil.mixColor(infoBaseTop, 0xFFE1E8F0, 0.73f);
                    int infoBottom = isCustomInfoColors() ? infoBottomColor.getArgb()
                            : HudRenderUtil.mixColor(infoBaseBottom, 0xFFB3C0D0, 0.72f);
                    int bracket = HudRenderUtil.scaleAlpha(HudRenderUtil.mixColor(
                            HudRenderUtil.mixColor(infoBaseTop, infoBaseBottom, 0.5f), 0xFFA5AFBB, 0.78f), row.progress);
                    listRenderer.render("[", textX + (row.labelWidth + detailGap) * fit, textY, new RenderColor(bracket), false);
                    listRenderer.renderQuadGradient(row.detail, textX + row.detailStart * fit, textY,
                            (idx, cp, x0, y0, x1, y1, out) -> {
                                out[0] = out[3] = HudRenderUtil.scaleAlpha(infoTop, row.progress);
                                out[1] = out[2] = HudRenderUtil.scaleAlpha(infoBottom, row.progress);
                            }, false);
                    listRenderer.render("]", textX + row.closeBracketStart * fit, textY, new RenderColor(bracket), false);
                }
            }
        } finally {
            if (activeTextScale >= 0f) listRenderer.end();
        }
    }

    private int waveColor(Row row, float y, float baseScale) {
        return HudRenderUtil.mixColor(row.palette.accent(), row.waveSecondary,
                ModuleListMotion.wave(y - renderY, baseScale, wavePhase));
    }

    private void resetRows() {
        rows.clear();
        rowIndex.clear();
        lastFrame = -1L;
        nextOrder = 0L;
        width = height = 0f;
    }

    private void observe(Object key, String label, String detail) {
        Row row = rowIndex.get(key);
        if (row == null) {
            row = new Row(key, nextOrder++);
            rowIndex.put(key, row);
            rows.add(row);
        }
        row.active = true;
        row.pendingLabel = label == null ? "" : label;
        row.pendingDetail = detail == null || detail.isEmpty() ? null : detail;
    }

    private static void measure(Row row, TextRenderer renderer, int screenW, float baseScale,
                                float detailGap, float bracketInset, float stringPad, float rectExtra) {
        row.label = row.pendingLabel;
        row.rawDetail = row.pendingDetail;
        row.detail = row.rawDetail;
        row.labelWidth = (float) renderer.getWidth(row.label, false);
        row.textWidth = row.labelWidth;
        if (row.detail != null) {
            float open = (float) renderer.getWidth("[", false);
            float close = (float) renderer.getWidth("]", false);
            float budget = Math.max(0f, screenW - row.labelWidth - detailGap - open - close
                    - 2f * bracketInset - stringPad - rectExtra - 5f * baseScale);
            row.detail = fitDetail(renderer, row.detail, budget);
            if (row.detail.isEmpty()) row.detail = null;
            else {
                row.detailStart = row.labelWidth + detailGap + open + bracketInset;
                row.closeBracketStart = row.detailStart + (float) renderer.getWidth(row.detail, false) + bracketInset;
                row.textWidth = row.closeBracketStart + close;
            }
        }
        row.naturalWidth = row.textWidth + stringPad + rectExtra;
    }

    @Override
    public boolean contains(float mx, float my) {
        return width > 0f && height > 0f && mx >= renderX && mx <= renderX + width
                && my >= renderY && my <= renderY + height;
    }

    /** Clip untrusted/variable module detail without ever cutting a UTF-16 surrogate pair. */
    private static String fitDetail(TextRenderer renderer, String detail, float availableWidth) {
        if (detail == null || detail.isEmpty()) return "";
        if (renderer.getWidth(detail, false) <= availableWidth) return detail;
        String ellipsis = "…";
        if (renderer.getWidth(ellipsis, false) > availableWidth) return "";
        int count = detail.codePointCount(0, detail.length());
        int low = 0;
        int high = count;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            int end = detail.offsetByCodePoints(0, mid);
            if (renderer.getWidth(detail.substring(0, end) + ellipsis, false) <= availableWidth) {
                low = mid;
            } else {
                high = mid - 1;
            }
        }
        return detail.substring(0, detail.offsetByCodePoints(0, low)) + ellipsis;
    }

    private int resolveCustomGradient(RGBColorValue color) {
        return color.isRainbow() ? parseRgbFallback(color.rainbowFallbackHex()) : color.getArgb();
    }

    private int parseRgbFallback(String hex) {
        if (hex == null || hex.isBlank()) return 0xFFFFFFFF;
        String s = hex.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.startsWith("0x") || s.startsWith("0X")) s = s.substring(2);
        try {
            int value = (int) Long.parseUnsignedLong(s, 16);
            if (s.length() <= 6) return 0xFF000000 | (value & 0x00FFFFFF);
            return value;
        } catch (NumberFormatException ignored) {
            return 0xFFFFFFFF;
        }
    }

    private boolean isThemeMode() {
        return colorMode.get() == ColorMode.THEME;
    }

    private boolean isCustomMode() {
        return colorMode.get() == ColorMode.CUSTOM;
    }

    private boolean isBlurEffect() {
        return bgEffect.get() == BgEffect.BLUR;
    }

    private boolean isCustomInfoColors() {
        return infoColorMode.get() == InfoColorMode.CUSTOM;
    }

    private boolean hasAnimatedTextGradient() {
        return textGradientMode.get() != AnimatedRenderColors.Mode.STATIC
                || (isCustomMode() && (textTopColor.isRainbow() || textBottomColor.isRainbow()));
    }

    private enum ColorMode implements EnumValue.IdProvider {
        THEME("Theme"),
        CUSTOM("Custom");

        private final String id;

        ColorMode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    private enum InfoColorMode implements EnumValue.IdProvider {
        AUTO("Auto"),
        CUSTOM("Custom");

        private final String id;

        InfoColorMode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    private enum BgEffect implements EnumValue.IdProvider {
        NONE("None"),
        BLUR("Blur");

        private final String id;

        BgEffect(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    private enum TextEffect implements EnumValue.IdProvider {
        NONE("None"),
        SHIMMER("Shimmer");

        private final String id;

        TextEffect(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    private static final class Row {
        private final Object key;
        private final long order;
        private final ModuleListMotion.Value reveal = new ModuleListMotion.Value();
        private final ModuleListMotion.Value widthMotion = new ModuleListMotion.Value();
        private final ModuleListMotion.Value reorder = new ModuleListMotion.Value();
        private final ModuleListMotion.PaletteTransition colors = new ModuleListMotion.PaletteTransition();
        private String pendingLabel;
        private String pendingDetail;
        private String label;
        private String rawDetail;
        private String detail;
        private boolean active;
        private boolean measured;
        private boolean initialized;
        private boolean positioned;
        private float labelWidth;
        private float detailStart;
        private float closeBracketStart;
        private float textWidth;
        private float naturalWidth;
        private float progress;
        private float offset;
        private float previousPacked;
        private float x;
        private float y;
        private float w;
        private float h;
        private int fillTop;
        private int fillBottom;
        private int gradientTop;
        private int gradientBottom;
        private int accent;
        private int waveSecondary;
        private ModuleListMotion.Palette palette;

        private Row(Object key, long order) {
            this.key = key;
            this.order = order;
        }

        private boolean drawable() {
            return progress > 0.004f && w > 0.01f && h > 0.01f;
        }
    }
}
