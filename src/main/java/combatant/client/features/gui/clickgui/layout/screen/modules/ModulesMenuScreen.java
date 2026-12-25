/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.modules;

import combatant.client.config.MainConfig;
import combatant.client.features.gui.clickgui.settings.ModuleSettings;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.ClickGuiSearch;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.module.ModuleComponent;
import combatant.client.features.gui.clickgui.settings.Setting;
import combatant.client.features.gui.clickgui.settings.SettingErrorView;
import combatant.client.features.gui.clickgui.settings.SettingRenderContext;
import combatant.client.features.gui.clickgui.settings.SettingRenderSurface;
import combatant.client.features.gui.clickgui.util.ClickGuiHintOverlay;
import combatant.client.features.gui.clickgui.util.ClickGuiI18n;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleSubcategoryDefinition;
import combatant.client.features.theme.Themes;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.runtime.animation.clock.FrameAnimationClock.VisualSource;
import combatant.client.util.FastFps;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGeometryComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlassComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiSurfaceEffectComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.Fonts;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiCompoundSdf;
import combatant.client.render.engine.ui.material.LiquidGlassPreset;
import combatant.client.render.engine.ui.material.UiLiquidGlassMaterial;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiStroke;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.helpers.ScissorFunction;
import combatant.client.render.helpers.SystemCursor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

// TODO: Rebuild the existing multi-panel modules layout using shared search, category panels, subcategory navigation, module rows, scroll views, settings form and tooltips. Preserve glass passes, category effects, transitions and existing visual design; remove manual row rendering, hit tests and per-control animation state.
public final class ModulesMenuScreen {
    @FunctionalInterface
    interface SettingRowRenderer {
        void render(Setting setting, float x, float y, float width, float mouseX, float mouseY);
    }

    interface SettingScissor {
        boolean push(float x, float y, float width, float height);

        void pop();
    }

    private static final SettingRowRenderer SAFE_SETTING_RENDERER = Setting::renderSafely;
    private static final SettingScissor MODULE_SETTING_SCISSOR = new SettingScissor() {
        @Override
        public boolean push(float x, float y, float width, float height) {
            return ScissorFunction.pushRaw(x, y, width, height);
        }

        @Override
        public void pop() {
            ScissorFunction.pop();
        }
    };

    private UiGeometryComponent<UiCompoundSdf, UiPaint> compoundComponent;
    private final UiDrawContext commands = CombatantRenderSystem.ui().drawContext();

    private static final float INPUT_READY_PROGRESS = 0.72f;
    private static final float PANEL_W = 115.0f;
    private static final float BASE_PANEL_H = 240.0f;
    private static final float PANEL_H = 255.0f;
    private static final float PANEL_GAP = 14.0f;
    private static final float BASE_HEADER_H = 24.0f;
    private static final float MODULE_HEADER_H = 39.0f;
    private static final float SUBCATEGORY_Y = 24.6f;
    private static final float SUBCATEGORY_H = 9.4f;
    private static final float SUBCATEGORY_SIDE_PAD = 5.5f;
    private static final float SUBCATEGORY_GAP = 2.0f;
    private static final float SUBCATEGORY_TEXT = 5.2f;
    private static final float SEPARATOR_H = 4.0f;
    private static final float MODULE_ROW_H = 20.0f;
    private static final float PANEL_RADIUS = 10.0f;
    private static final float TEXT_LEFT_PADDING = 10.0f;
    private static final float HOVER_DESCRIPTION_MAX_W = 290.0f;
    private static final float HOVER_DESCRIPTION_FONT = 11.0f;
    private static final float HOVER_DESCRIPTION_MARQUEE_SPEED = 24.0f;
    private static final float HOVER_DESCRIPTION_MARQUEE_GAP = 34.0f;
    private static final float HOVER_DESCRIPTION_MARQUEE_PAUSE_SEC = 0.85f;
    private static final float HOVER_DESCRIPTION_FADE_W = 13.0f;

    private static final float LIQUID_GLASS_LOGICAL_SCALE = 3.0f;
    private static float ACTIVE_PORT_SCALE = LIQUID_GLASS_LOGICAL_SCALE;

    /** ClickGUI has its own weather switch, separate from per-widget HUD controls. */
    private static UiLiquidGlassMaterial climateGlass(UiLiquidGlassMaterial base) {
        var clickGui = combatant.client.features.module.Modules.get(
                combatant.client.features.module.modules.misc.ClickGui.class);
        if (clickGui == null || !clickGui.environmentalEffectsEnabled()) return base;
        var visual = combatant.client.features.gui.hud.HudClimateSurface.glassVisual(true);
        return visual.custom() && !base.visual().custom() ? base.withVisual(visual) : base;
    }

    private final List<ModulesMenuPanel> panels = new ArrayList<>();

    private float areaX;
    private float areaY;
    private float areaW;
    private float areaH;
    private float scale = 1.0f;
    private float screenAnim = 0.0f;
    private boolean openTarget = false;

    private float searchAnim = 0.0f;
    private boolean lastSearchMode;
    private float searchX;
    private float searchY;
    private float searchW;
    private float searchH;

    private TextRenderer regular;
    private TextRenderer medium;
    private TextRenderer semibold;
    private TextRenderer comfortaa;
    private long fontGeneration = Long.MIN_VALUE;

    private static final String PREVIEW_ACTION_HOVER_KEY = "\u0000preview-action";
    private String frameHoverDescriptionId;
    private String frameHoverDescription;
    private ModulesMenuCategory frameHoverDescriptionCategory;
    private String activeHoverDescriptionId;
    private String activeHoverDescription;
    private ModulesMenuCategory activeHoverDescriptionCategory;
    private float hoverDescriptionAnim;
    private long hoverDescriptionMarqueeStartNanos;

    public ModulesMenuScreen() {
        ModulesMenuCategory[] values = ModulesMenuCategory.values();
        for (int i = 0; i < values.length; i++) {
            panels.add(new ModulesMenuPanel(values[i], i));
        }
    }

    private static float easeOutCubic(float t) {
        t = ScalarInterpolation.clampIeee(t, 0.0f, 1.0f);
        float inv = 1.0f - t;
        return 1.0f - inv * inv * inv;
    }

    static float computePortScale() {
        return ACTIVE_PORT_SCALE;
    }

    private static float computePortScale(float areaW, float areaH) {
        float designW = PANEL_W * ModulesMenuCategory.values().length + PANEL_GAP * (ModulesMenuCategory.values().length - 1);
        float sideMargin = Math.max(28.0f, areaW * 0.03f);
        float verticalReserve = Math.max(56.0f, areaH * 0.10f);

        float fitX = Math.max(1.0f, (areaW - sideMargin * 2.0f) / designW);
        float fitY = Math.max(1.0f, (areaH - verticalReserve) / (PANEL_H + 30.0f));
        float fit = Math.min(fitX, fitY);

        return ScalarInterpolation.clampIeee(Math.min(LIQUID_GLASS_LOGICAL_SCALE, fit), 2.55f, LIQUID_GLASS_LOGICAL_SCALE);
    }

    static boolean isModuleListEditHeld() {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.getWindow() == null || ClickGuiSearch.isActive()) {
            return false;
        }
        return combatant.client.input.CombatantInput.state().isPressed(
                combatant.client.input.InputDevice.KEYBOARD, combatant.client.input.InputKeys.E);
    }

    private static float middle(float child, float parent) {
        return (parent - child) * 0.5f;
    }

    private static float textHeight(TextRenderer renderer, float size) {
        return LayoutRender2D.textHeight(renderer, size);
    }

    static boolean settingRowIntersectsViewport(float rowY, float rowHeight, float clipY, float clipHeight) {
        return rowHeight > 0.0f && rowY + rowHeight > clipY && rowY < clipY + clipHeight;
    }

    static float renderSettingRows(
            List<Setting> settings,
            List<ModulesMenuPanel.SettingHit> hits,
            float settingsX,
            float settingsW,
            float clipY,
            float clipH,
            float scroll,
            float mouseX,
            float mouseY,
            SettingRowRenderer renderer,
            SettingScissor scissor
    ) {
        float y = clipY - scroll;
        float total = 0.0f;
        for (Setting setting : settings) {
            float vis = setting.updateVisibilitySafely();
            if (!setting.isVisibilityTargetVisibleSafely() && vis <= 0.01f) continue;

            float baseH = setting.getHeightSafely();
            float h = baseH * vis;
            if (h > 0.5f) {
                hits.add(new ModulesMenuPanel.SettingHit(setting, settingsX, y, settingsW, h));
                if (settingRowIntersectsViewport(y, h, clipY, clipH)) {
                    float slide = (-baseH + baseH * vis) * 0.5f;
                    boolean settingClipped = scissor.push(settingsX, y, settingsW, h);
                    if (settingClipped) {
                        try {
                            renderer.render(setting, settingsX, y + slide, settingsW, mouseX, mouseY);
                        } finally {
                            scissor.pop();
                        }
                    }
                }
            }
            y += h;
            total += h;
        }
        return total;
    }

    static boolean inside(float mx, float my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static int withAlpha(int color, float alpha) {
        float a = ScalarInterpolation.clampIeee(alpha, 0.0f, 1.0f);
        int ca = (color >>> 24) & 0xFF;
        int na = Math.round(ca * a);
        return (color & 0x00FFFFFF) | ((na & 0xFF) << 24);
    }

    private static int withAlpha(int color, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (color & 0x00FFFFFF) | (a << 24);
    }

    private static int mix(int from, int to, float t) {
        t = ScalarInterpolation.clampIeee(t, 0.0f, 1.0f);

        int a = Math.round(((from >>> 24) & 0xFF) * (1.0f - t) + ((to >>> 24) & 0xFF) * t);
        int r = Math.round(((from >>> 16) & 0xFF) * (1.0f - t) + ((to >>> 16) & 0xFF) * t);
        int g = Math.round(((from >>> 8) & 0xFF) * (1.0f - t) + ((to >>> 8) & 0xFF) * t);
        int b = Math.round((from & 0xFF) * (1.0f - t) + (to & 0xFF) * t);

        return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    public void open() {
        openTarget = true;
    }

    public void close() {
        openTarget = false;
        ClickGuiSearch.deactivate();
        if (!ClickGuiRenderer.isClosingForExit()) {
            screenAnim = 0.0f;
            resetTransientState();
        }
    }

    public boolean isVisible() {
        return openTarget || screenAnim > 0.001f;
    }

    public void layout(float x, float y, float w, float h) {
        this.areaX = x;
        this.areaY = y;
        this.areaW = Math.max(1.0f, w);
        this.areaH = Math.max(1.0f, h);
        this.scale = computePortScale(areaW, areaH);
        ACTIVE_PORT_SCALE = this.scale;

        float pw = PANEL_W * scale;
        float ph = PANEL_H * scale;
        float gap = PANEL_GAP * scale;
        float total = (pw + gap) * panels.size() - gap;

        float outerPadX = 18.0f * scale;
        float outerPadTop = 6.0f * scale;
        float outerPadBottom = 26.0f * scale;

        float layoutW = Math.max(total, areaW - outerPadX * 2.0f);
        float startX = areaX + (layoutW - total) * 0.5f + (areaW - layoutW) * 0.5f;
        startX = Math.max(areaX + outerPadX, startX);

        float basePh = BASE_PANEL_H * scale;
        float py = areaY + outerPadTop + Math.max(0.0f, (areaH - outerPadTop - outerPadBottom - basePh) * 0.5f);
        float maxPanelY = areaY + areaH - outerPadBottom - ph;
        if (py > maxPanelY) py = Math.max(areaY + outerPadTop, maxPanelY);
        for (int i = 0; i < panels.size(); i++) {
            ModulesMenuPanel panel = panels.get(i);
            float targetX = startX + i * (pw + gap);
            float panelT = panelProgress(i);
            float eased = easeOutCubic(panelT);
            float drop = -(38.0f + i * 3.5f) * scale * (1.0f - eased);
            float settle = (float) Math.sin(panelT * Math.PI) * 4.5f * scale;

            panel.x = targetX;
            panel.y = py + drop + settle;
            panel.w = pw;
            panel.h = ph;
            panel.anim = panelT;
        }

        searchW = 100.0f * scale;
        searchH = 20.0f * scale;
        searchX = areaX + areaW * 0.5f - searchW * 0.5f;

        float panelBottom = py + ph;
        float visibleSearchY = panelBottom + 6.0f * scale;
        float maxVisibleSearchY = areaY + areaH - searchH - 8.0f * scale;
        if (visibleSearchY > maxVisibleSearchY) {
            visibleSearchY = maxVisibleSearchY;
        }

        float hiddenSearchY = visibleSearchY + 12.0f * scale;
        searchY = ScalarInterpolation.lerpClampedNativePrecision(hiddenSearchY, visibleSearchY, searchAnim);
    }

    public void render(float mouseX, float mouseY) {
        ensureFonts();
        ModulesMenuStyle.syncTheme();

        float dt = FastFps.frameTiming().frameDeltaSeconds();
        float target = openTarget ? 1.0f : 0.0f;

        screenAnim = ScalarInterpolation.stepByRateIeee(screenAnim, target, dt, openTarget ? 4.8f : 7.5f);
        screenAnim = ScalarInterpolation.snapWithinIeee(screenAnim, target, 0.01f);

        if (screenAnim <= 0.001f && !openTarget) {
            resetTransientState();
            return;
        }

        boolean searchMode = ClickGuiSearch.isActive() || ClickGuiSearch.hasQuery();
        if (searchMode != lastSearchMode) {
            for (ModulesMenuPanel panel : panels) {
                panel.modulesScroll = 0.0f;
                panel.modulesSmoothScroll = 0.0f;
                panel.maxModulesScroll = 0.0f;
                panel.subcategoryContentAnim = 0.08f;
            }
            lastSearchMode = searchMode;
        }
        searchAnim = ScalarInterpolation.stepByRateIeee(searchAnim, searchMode ? 1.0f : 0.0f, dt, 10.0f);
        searchAnim = ScalarInterpolation.snapWithinIeee(searchAnim, searchMode ? 1.0f : 0.0f, 0.01f);

        layout(areaX, areaY, areaW, areaH);

        frameHoverDescriptionId = null;
        frameHoverDescription = null;
        frameHoverDescriptionCategory = null;

        for (ModulesMenuPanel panel : panels) {
            if (panel.isDraggingScrollbar()) panel.updateScrollbarDrag(mouseX, mouseY);
            float alpha = panelAlpha(panel);
            if (alpha <= 0.001f) continue;
            try (RenderWarpStack.Scope ignored = pushPanelDropWarp(panel)) {
                renderPanelGlass(panel, alpha);
            }
        }

        renderSearchGlass(1.0f);

        for (ModulesMenuPanel panel : panels) {
            float alpha = panelAlpha(panel);
            if (alpha <= 0.001f) continue;
            try (RenderWarpStack.Scope ignored = pushPanelDropWarp(panel)) {
                renderPanel(panel, mouseX, mouseY, alpha);
            }
        }

        updateHoverDescription(dt);
        renderHoverDescription();
        renderSearch(mouseX, mouseY);
        renderHints();

        LayoutRender2D.flushRenderer();
    }

    public void renderGlassPass(float alphaFactor) {
        if (screenAnim <= 0.001f) return;

        float passAlpha = ScalarInterpolation.clampIeee(alphaFactor, 0.0f, 1.0f);
        for (ModulesMenuPanel panel : panels) {
            float alpha = panelAlpha(panel) * passAlpha;
            if (alpha <= 0.001f) continue;
            try (RenderWarpStack.Scope ignored = pushPanelDropWarp(panel)) {
                renderPanelGlass(panel, alpha);
            }
        }
        renderSearchGlass(passAlpha);
    }

    public boolean mousePressed(float mouseX, float mouseY, int button) {
        if (!isInteractive()) return false;

        if (button == combatant.client.input.InputKeys.MOUSE_LEFT && inside(mouseX, mouseY, searchX, searchY, searchW, searchH)) {
            ClickGuiSearch.setActive(true);
            ClickGuiSearch.editor().layout(searchX + 8f * scale, searchW - 16f * scale, regular, 8f * scale);
            ClickGuiSearch.editor().beginDrag(mouseX, false);
            return true;
        }

        for (ModulesMenuPanel panel : panels) {
            if (!inside(mouseX, mouseY, panel.x, panel.y, panel.w, panel.h)) continue;
            return panel.mousePressed(mouseX, mouseY, button);
        }

        if (button == combatant.client.input.InputKeys.MOUSE_LEFT && ClickGuiSearch.isActive()) {
            ClickGuiSearch.unfocus();
            return true;
        }

        return false;
    }

    public void mouseReleased(float mouseX, float mouseY, int button) {
        if (!isInteractive()) return;

        if (button == combatant.client.input.InputKeys.MOUSE_LEFT) combatant.client.util.text.SingleLineTextInput.mouseReleased();
        for (ModulesMenuPanel panel : panels) {
            panel.mouseReleased(mouseX, mouseY, button);
        }
    }

    public boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        if (!isInteractive()) return false;
        for (ModulesMenuPanel panel : panels) {
            if (!inside(mouseX, mouseY, panel.x, panel.y, panel.w, panel.h)) continue;
            panel.scroll(mouseX, mouseY, amount);
            return true;
        }

        return false;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!isInteractive()) return false;
        if (isHintToggle(keyCode, modifiers)) {
            MainConfig config = MainConfig.get();
            config.setClickGuiModulesHintsEnabled(!config.isClickGuiModulesHintsEnabled());
            return true;
        }

        boolean shortcut = (modifiers & combatant.client.input.InputModifierMask.SHORTCUT) != 0;

        if (shortcut && scanCode == 'f') {
            ClickGuiSearch.setActive(!ClickGuiSearch.isActive());
            return true;
        }

        if (ClickGuiSearch.isActive()) {
            if (keyCode == combatant.client.input.InputKeys.ESCAPE) {
                ClickGuiSearch.setActive(false);
                return true;
            }

            if (ClickGuiSearch.keyPressed(keyCode, scanCode, modifiers)) return true;
            return true;
        }

        if (keyCode == combatant.client.input.InputKeys.ESCAPE) {
            ModulesMenuPanel nearest = nearestOpenSettingsPanel(ClickGuiRenderer.mouseX(), ClickGuiRenderer.mouseY());
            if (nearest != null) return nearest.keyPressed(keyCode, scanCode, modifiers);
        }
        for (ModulesMenuPanel panel : panels) {
            if (panel.keyPressed(keyCode, scanCode, modifiers)) return true;
        }

        return false;
    }

    /** Select the nearest open category, not the first category in registration order. */
    private ModulesMenuPanel nearestOpenSettingsPanel(float mx, float my) {
        ModulesMenuPanel closest = null;
        float bestDistance = Float.POSITIVE_INFINITY;
        for (ModulesMenuPanel panel : panels) {
            if (!panel.hasOpenSettings()) continue;
            float dx = Math.max(Math.max(panel.x - mx, 0f), mx - (panel.x + panel.w));
            float dy = Math.max(Math.max(panel.y - my, 0f), my - (panel.y + panel.h));
            float distance = dx * dx + dy * dy;
            if (distance < bestDistance) {
                bestDistance = distance;
                closest = panel;
            }
        }
        return closest;
    }

    private static boolean isHintToggle(int keyCode, int modifiers) {
        return keyCode == combatant.client.input.InputKeys.H && (modifiers & combatant.client.input.InputModifierMask.ALT) != 0;
    }

    public boolean charTyped(char chr, int modifiers) {
        if (!isInteractive()) return false;
        if (ClickGuiSearch.isActive()) {
            ClickGuiSearch.append(chr);
            return true;
        }

        for (ModulesMenuPanel panel : panels) {
            if (panel.charTyped(chr, modifiers)) return true;
        }

        return false;
    }

    private float panelProgress(int index) {
        if (panels.isEmpty()) return screenAnim;
        float stagger = 0.055f;
        float span = Math.max(0.20f, 1.0f - stagger * Math.max(0, panels.size() - 1));
        return ScalarInterpolation.clampIeee((screenAnim - index * stagger) / span, 0.0f, 1.0f);
    }

    private float panelAlpha(ModulesMenuPanel panel) {
        return easeOutCubic(panel.anim);
    }

    private boolean isInteractive() {
        return openTarget && screenAnim >= INPUT_READY_PROGRESS;
    }

    private RenderWarpStack.Scope pushPanelDropWarp(ModulesMenuPanel panel) {
        float t = easeOutCubic(panel.anim);
        if (t >= 0.999f) return RenderWarpStack.push(null);
        float inv = 1.0f - t;
        return RenderWarpStack.pushPerspectiveWarp(
                panel.x,
                panel.y,
                panel.w,
                panel.h,
                0.0f,
                -9.0f * inv,
                0.0f,
                3.4f,
                0.82f,
                0.94f + 0.06f * t
        );
    }

    private void resetTransientState() {
        frameHoverDescriptionId = null;
        frameHoverDescription = null;
        frameHoverDescriptionCategory = null;
        activeHoverDescriptionId = null;
        activeHoverDescription = null;
        hoverDescriptionAnim = 0.0f;
        lastSearchMode = false;
        for (ModulesMenuPanel panel : panels) {
            panel.selected = null;
            panel.selectedTitle = null;
            panel.selectedSettings.clear();
            panel.settingsScroll = 0.0f;
            panel.settingsSmoothScroll = 0.0f;
            panel.modulesScroll = 0.0f;
            panel.modulesSmoothScroll = 0.0f;
            panel.swap = 0.0f;
            panel.subcategoryIndicatorReady = false;
            panel.subcategoryContentAnim = 1.0f;
            panel.subcategoryDirection = 1;
            panel.hits.clear();
            panel.settingHits.clear();
            panel.subcategoryHits.clear();
        }
    }

    private void renderPanelGlass(ModulesMenuPanel panel, float alpha) {
        if (alpha <= 0.001f) return;
        // Glass can be collected in a separate backdrop pass before renderPanel().
        panel.syncGlassMaterial();

        LayoutRender2D.roundedSoftShadow(
                panel.x,
                panel.y,
                panel.w,
                panel.h,
                PANEL_RADIUS * scale,
                18.0f * scale,
                0.018f,
                withAlpha(ModulesMenuStyle.shadow(), alpha)
        );

        float materialAlpha = alpha >= 0.999f ? 1.0f : alpha;
        drawLiquidGlass(panel.x, panel.y, panel.w, panel.h, PANEL_RADIUS * scale,
                materialAlpha, panel.glass);
    }

    private void renderPanel(ModulesMenuPanel panel, float mouseX, float mouseY, float alpha) {
        panel.update();

        int text = withAlpha(ModulesMenuStyle.text(), alpha);
        int muted = withAlpha(ModulesMenuStyle.textMuted(), alpha);
        int split = withAlpha(ModulesMenuStyle.split(), alpha);
        int veil = withAlpha(ModulesMenuStyle.panelBgGlassDark(), alpha * 0.30f);
        LayoutRender2D.roundedQuad(panel.x, panel.y, panel.w, panel.h, PANEL_RADIUS * scale, veil, veil, veil, veil);

        panel.hits.clear();
        panel.settingHits.clear();
        panel.subcategoryHits.clear();

        float titleY = panel.y + middle(textHeight(semibold, 9.0f * scale), BASE_HEADER_H * scale) + 0.5f * scale;
        LayoutRender2D.drawText(semibold, panel.category.title(), panel.x + TEXT_LEFT_PADDING * scale, titleY, 9.0f * scale, text, false);
        drawCategoryIcon(panel, muted);

        if (panel.swap < 0.999f) {
            float modulePageAlpha = alpha * (1.0f - panel.swap);
            float subcategoryVisibility = 1.0f - Easing.OUT_CUBIC.applyClampedIeee(searchAnim);
            renderSubcategoryBar(panel, mouseX, mouseY, modulePageAlpha * subcategoryVisibility);
            renderModulePage(panel, mouseX, mouseY, modulePageAlpha);
        }

        if (panel.swap > 0.001f) {
            renderSettingsPage(panel, mouseX, mouseY, alpha * panel.swap);
        }

        float searchCollapse = Easing.OUT_CUBIC.applyClampedIeee(searchAnim);
        float moduleHeaderH = ScalarInterpolation.lerpClampedNativePrecision(MODULE_HEADER_H, BASE_HEADER_H, searchCollapse);
        float headerH = moduleHeaderH + (BASE_HEADER_H - moduleHeaderH) * panel.swap;
        LayoutRender2D.rect(
                panel.x + 8.0f * scale,
                panel.y + headerH * scale,
                panel.w - 16.0f * scale,
                0.5f * scale,
                split
        );
    }

    private void renderSubcategoryBar(ModulesMenuPanel panel, float mouseX, float mouseY, float alpha) {
        if (alpha <= 0.001f) {
            panel.subcategoryViewportX = panel.subcategoryViewportY = 0.0f;
            panel.subcategoryViewportW = panel.subcategoryViewportH = 0.0f;
            return;
        }
        List<ModuleSubcategoryDefinition> subcategories = panel.category.subcategories();
        if (subcategories.isEmpty()) return;

        float rowX = panel.x + SUBCATEGORY_SIDE_PAD * scale;
        float rowY = panel.y + SUBCATEGORY_Y * scale;
        float rowW = panel.w - SUBCATEGORY_SIDE_PAD * 2.0f * scale;
        float rowH = SUBCATEGORY_H * scale;
        float gap = SUBCATEGORY_GAP * scale;
        float fontSize = SUBCATEGORY_TEXT * scale;
        float radius = rowH * 0.5f;

        float[] itemWidths = new float[subcategories.size()];
        float contentW = gap * Math.max(0, subcategories.size() - 1);
        float minItemW = 26.0f * scale;
        float horizontalTextPad = 8.0f * scale;
        for (int i = 0; i < subcategories.size(); i++) {
            float preferred = LayoutRender2D.textWidth(medium, subcategories.get(i).displayName(), fontSize)
                    + horizontalTextPad * 2.0f;
            itemWidths[i] = Math.max(minItemW, preferred);
            contentW += itemWidths[i];
        }

        // Fill the row while it fits. Addon-defined groups switch to horizontal scrolling instead
        // of shrinking labels below their readable width.
        if (contentW < rowW) {
            float extra = (rowW - contentW) / subcategories.size();
            for (int i = 0; i < itemWidths.length; i++) itemWidths[i] += extra;
            contentW = rowW;
        }

        panel.maxSubcategoryScroll = Math.max(0.0f, contentW - rowW);
        panel.subcategoryScroll = ScalarInterpolation.clampIeee(
                panel.subcategoryScroll, 0.0f, panel.maxSubcategoryScroll);
        panel.subcategorySmoothScroll = ScalarInterpolation.clampIeee(
                panel.subcategorySmoothScroll, 0.0f, panel.maxSubcategoryScroll);
        boolean searchMode = ClickGuiSearch.isActive() || ClickGuiSearch.hasQuery();
        if (searchMode) {
            panel.subcategoryViewportX = panel.subcategoryViewportY = 0.0f;
            panel.subcategoryViewportW = panel.subcategoryViewportH = 0.0f;
        } else {
            panel.subcategoryViewportX = rowX;
            panel.subcategoryViewportY = rowY - 1.6f * scale;
            panel.subcategoryViewportW = rowW;
            panel.subcategoryViewportH = rowH + 3.2f * scale;
        }

        ModuleSubcategoryDefinition active = panel.activeSubcategory();
        float selectedTargetX = rowX;
        float selectedTargetW = itemWidths[0];
        float[] contentXs = new float[subcategories.size()];
        float[] hoverValues = new float[subcategories.size()];
        float cursor = rowX;
        for (int i = 0; i < subcategories.size(); i++) {
            contentXs[i] = cursor;
            ModuleSubcategoryDefinition subcategory = subcategories.get(i);
            if (active != null && active.key().equals(subcategory.key())) {
                selectedTargetX = cursor;
                selectedTargetW = itemWidths[i];
            }
            cursor += itemWidths[i] + gap;
        }
        panel.animateSubcategoryIndicator(selectedTargetX, selectedTargetW);

        UiDrawContext renderer = CombatantRenderSystem.ui().drawContext();
        Themes.GradientSpec buttonGradient = Themes.hudSelectionGradient();
        float gradientAngle = buttonGradient.angleDeg();
        float scroll = panel.subcategorySmoothScroll;
        boolean viewportHover = inside(mouseX, mouseY, rowX, rowY, rowW, rowH);

        float hintFadeDistance = 7.5f * scale;
        float leftHintTarget = panel.maxSubcategoryScroll > 0.5f
                ? ScalarInterpolation.clampUnitIeee(scroll / Math.max(0.001f, hintFadeDistance))
                : 0.0f;
        float rightHintTarget = panel.maxSubcategoryScroll > 0.5f
                ? ScalarInterpolation.clampUnitIeee((panel.maxSubcategoryScroll - scroll) / Math.max(0.001f, hintFadeDistance))
                : 0.0f;
        panel.animateSubcategoryScrollHints(leftHintTarget, rightHintTarget);

        // The optical/stroke footprint is wider than the logical hit area. Keep the scroll viewport
        // strict for input, but give the renderer enough guard band so the first/last pill is not
        // visibly cut by scissor.
        float clipPadX = 2.4f * scale;
        float clipPadY = 2.2f * scale;
        boolean clipped = ScissorFunction.pushRaw(
                rowX - clipPadX, rowY - clipPadY,
                rowW + clipPadX * 2.0f, rowH + clipPadY * 2.0f);
        try {
            for (int i = 0; i < subcategories.size(); i++) {
                ModuleSubcategoryDefinition subcategory = subcategories.get(i);
                float x = contentXs[i] - scroll;
                float itemW = itemWidths[i];
                boolean hovered = !searchMode && viewportHover && inside(mouseX, mouseY, x, rowY, itemW, rowH);
                float hover = panel.subcategoryHoverAnim(subcategory, hovered);
                hoverValues[i] = hover;
                if (hovered) SystemCursor.set(SystemCursor.CursorType.HAND);
                if (!searchMode) {
                    panel.subcategoryHits.add(new ModulesMenuPanel.SubcategoryHit(subcategory, x, rowY, itemW, rowH));
                }

                UiBoxShape shape = UiBoxShape.rounded(x, rowY, itemW, rowH, radius);

                int themeGlass = mix(buttonGradient.start(), buttonGradient.end(), 0.50f);
                int glassRgb = mix(ModulesMenuStyle.panelBgGlassDark(), themeGlass,
                        0.72f + 0.08f * hover);
                int glassTint = withAlpha(glassRgb, Math.round(alpha * (108.0f + 18.0f * hover)));
                renderer.submit(UiBoxComponent.box(shape, UiPaint.linear(glassTint, glassTint, gradientAngle, 0.0f)));

                int idleStart = withAlpha(buttonGradient.start(), Math.round(alpha * (7.0f + 5.0f * hover)));
                int idleEnd = withAlpha(buttonGradient.end(), Math.round(alpha * (5.0f + 5.0f * hover)));
                renderer.submit(UiBoxComponent.box(shape, UiPaint.linear(idleStart, idleEnd, gradientAngle, 0.0f)));

                int strokeStart = withAlpha(buttonGradient.start(), Math.round(alpha * (17.0f + 10.0f * hover)));
                int strokeEnd = withAlpha(buttonGradient.end(), Math.round(alpha * (14.0f + 9.0f * hover)));
                renderer.submit(UiBoxComponent.boxStroke(
                        shape,
                        UiPaint.linear(strokeStart, strokeEnd, gradientAngle, 0.0f),
                        UiStroke.of(0.22f * scale)
                ));
            }

            // Faster lead/trail movement. There is still no threshold swap: both lobes converge into
            // the target continuously, but the whole transition now finishes in ~150 ms.
            float progress = ScalarInterpolation.clampUnitIeee(panel.subcategoryIndicatorProgress);
            float leadProgress = Easing.OUT_QUINT.applyClampedIeee(ScalarInterpolation.clampUnitIeee(progress * 1.10f));
            float trailProgress = Easing.OUT_CUBIC.applyClampedIeee(
                    ScalarInterpolation.clampUnitIeee((progress - 0.035f) / 0.965f)
            );
            float motion = (float) Math.sin(Math.PI * progress);

            float leadX = ScalarInterpolation.lerpClampedNativePrecision(
                    panel.subcategoryIndicatorStartX, panel.subcategoryIndicatorTargetX, leadProgress) - scroll;
            float leadW = ScalarInterpolation.lerpClampedNativePrecision(
                    panel.subcategoryIndicatorStartW, panel.subcategoryIndicatorTargetW, leadProgress);
            float trailX = ScalarInterpolation.lerpClampedNativePrecision(
                    panel.subcategoryIndicatorStartX, panel.subcategoryIndicatorTargetX, trailProgress) - scroll;
            float trailW = ScalarInterpolation.lerpClampedNativePrecision(
                    panel.subcategoryIndicatorStartW, panel.subcategoryIndicatorTargetW, trailProgress);

            float smoothing = (2.15f + 0.80f * motion) * scale;
            UiCompoundSdf activeShape = UiCompoundSdf.smoothBoxUnion(
                    UiRect.of(trailX, rowY, trailW, rowH), radius,
                    UiRect.of(leadX, rowY, leadW, rowH), radius,
                    smoothing
            );

            int activeThemeGlass = mix(buttonGradient.start(), buttonGradient.end(), 0.50f);
            int activeGlassRgb = mix(ModulesMenuStyle.panelBgGlassDark(), activeThemeGlass, 0.86f);
            int activeGlassTint = withAlpha(activeGlassRgb, Math.round(alpha * 148.0f));
            if (compoundComponent == null) compoundComponent = commands.component(UiCompoundSdf.class, UiPaint.class);
            commands.submit(compoundComponent.set(activeShape, UiPaint.linear(activeGlassTint, activeGlassTint, gradientAngle, 0.0f))
                    .style(UiStroke.NONE, true));

            int activeStart = withAlpha(buttonGradient.start(), Math.round(alpha * 20.0f));
            int activeEnd = withAlpha(buttonGradient.end(), Math.round(alpha * 15.0f));
            if (compoundComponent == null) compoundComponent = commands.component(UiCompoundSdf.class, UiPaint.class);
            commands.submit(compoundComponent.set(activeShape, UiPaint.linear(activeStart, activeEnd, gradientAngle, 0.0f))
                    .style(UiStroke.NONE, true));

            int activeStrokeStart = withAlpha(buttonGradient.start(), Math.round(alpha * 48.0f));
            int activeStrokeEnd = withAlpha(buttonGradient.end(), Math.round(alpha * 40.0f));
            if (compoundComponent == null) compoundComponent = commands.component(UiCompoundSdf.class, UiPaint.class);
            commands.submit(compoundComponent.set(activeShape, UiPaint.linear(activeStrokeStart, activeStrokeEnd, gradientAngle, 0.0f))
                    .style(UiStroke.of(0.30f * scale), false));

            for (int i = 0; i < subcategories.size(); i++) {
                ModuleSubcategoryDefinition subcategory = subcategories.get(i);
                float x = contentXs[i] - scroll;
                float itemW = itemWidths[i];
                float hover = hoverValues[i];
                boolean selected = active != null && active.key().equals(subcategory.key());
                String label = subcategory.displayName();
                float textW = LayoutRender2D.textWidth(medium, label, fontSize);
                float textH = textHeight(medium, fontSize);
                float textX = x + (itemW - textW) * 0.5f;
                float textY = rowY + (rowH - textH) * 0.5f - 0.10f * scale;
                int color = selected
                        ? withAlpha(ModulesMenuStyle.text(), alpha)
                        : mix(
                                withAlpha(ModulesMenuStyle.textMuted(), alpha),
                                withAlpha(ModulesMenuStyle.text(), alpha),
                                0.52f + hover * 0.40f
                        );
                LayoutRender2D.drawText(medium, label, textX, textY, fontSize, color, false);
            }
        } finally {
            if (clipped) ScissorFunction.pop();
        }

        renderSubcategoryScrollHints(panel, rowX, rowY, rowW, rowH, alpha);
    }

    private void renderSubcategoryScrollHints(ModulesMenuPanel panel,
                                              float rowX,
                                              float rowY,
                                              float rowW,
                                              float rowH,
                                              float alpha) {
        float left = Easing.OUT_CUBIC.applyClampedIeee(panel.subcategoryLeftHintAnim);
        float right = Easing.OUT_CUBIC.applyClampedIeee(panel.subcategoryRightHintAnim);
        if (Math.max(left, right) <= 0.002f || alpha <= 0.002f) return;

        float fadeW = 10.5f * scale;
        int edgeRgb = ModulesMenuStyle.panelBgGlassDark();
        if (left > 0.002f) {
            int edge = withAlpha(edgeRgb, Math.round(alpha * left * 176.0f));
            int clear = withAlpha(edgeRgb, 0);
            LayoutRender2D.rectQuad(rowX - 0.15f * scale, rowY - 0.55f * scale,
                    fadeW, rowH + 1.10f * scale, edge, clear, clear, edge);
            drawSubcategoryScrollChevron("chevron-left",
                    rowX + 1.25f * scale, rowY, rowH, alpha * left, -1.0f);
        }
        if (right > 0.002f) {
            int edge = withAlpha(edgeRgb, Math.round(alpha * right * 176.0f));
            int clear = withAlpha(edgeRgb, 0);
            LayoutRender2D.rectQuad(rowX + rowW - fadeW + 0.15f * scale, rowY - 0.55f * scale,
                    fadeW, rowH + 1.10f * scale, clear, edge, edge, clear);
            drawSubcategoryScrollChevron("chevron-right",
                    rowX + rowW - 6.45f * scale, rowY, rowH, alpha * right, 1.0f);
        }
    }

    private void drawSubcategoryScrollChevron(String icon,
                                               float x,
                                               float rowY,
                                               float rowH,
                                               float alpha,
                                               float direction) {
        float iconSize = 5.15f * scale;
        float iconY = rowY + (rowH - iconSize) * 0.5f;
        // Tiny motion keeps the hint perceptible without turning it into a pulsing CTA.
        float pulse = (float) Math.sin(FastFps.frameTiming().phase(0.0045f, VisualSource.MONOTONIC));
        float travel = pulse * 0.28f * scale * direction * ScalarInterpolation.clampUnitIeee(alpha);
        int iconColor = withAlpha(ModulesMenuStyle.text(), Math.round(alpha * 216.0f));
        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(icon, x + travel, iconY, iconSize, iconSize,
                SvgRenderOptions.overrideColor(iconColor)));
    }

    private void renderModulePage(ModulesMenuPanel panel, float mouseX, float mouseY, float alpha) {
        if (alpha <= 0.001f) return;

        float categorySwitch = Easing.OUT_QUINT.applyClampedIeee(panel.subcategoryContentAnim);
        float switchAlpha = ScalarInterpolation.clampIeee(categorySwitch, 0.0f, 1.0f);
        alpha *= switchAlpha;
        if (alpha <= 0.001f) return;

        float switchOffset = (1.0f - categorySwitch) * 4.0f * scale * panel.subcategoryDirection;
        float pageX = panel.x - panel.w * panel.swap + switchOffset;
        float searchCollapse = Easing.OUT_CUBIC.applyClampedIeee(searchAnim);
        float moduleHeaderH = ScalarInterpolation.lerpClampedNativePrecision(MODULE_HEADER_H, BASE_HEADER_H, searchCollapse);
        float listY = panel.y + (moduleHeaderH + SEPARATOR_H - 1.0f) * scale;
        float clipY = panel.y + (moduleHeaderH + SEPARATOR_H) * scale;
        float clipH = panel.h - (moduleHeaderH + SEPARATOR_H) * scale - 0.5f * scale;

        boolean clipped = ScissorFunction.pushRaw(panel.x, clipY, panel.w, clipH);
        try {
            LayoutRender2D.flushRenderer();
            float listW = Math.max(1.0f, panel.w - 7.0f * scale);

            float y = listY - panel.modulesSmoothScroll;
            float total = 0.0f;

            boolean globalSearch = ClickGuiSearch.isActive() || ClickGuiSearch.hasQuery();
            ModuleSubcategoryDefinition subcategoryFilter = globalSearch ? null : panel.activeSubcategory();
            List<ModuleComponent.CardEntry> entries = ModulesMenuResolver.buildCards(panel.category, subcategoryFilter);
            boolean panelShapeClip = false;
            try {
                for (ModuleComponent.CardEntry entry : entries) {
                    if (!ClickGuiSearch.matches(entry.title(), entry.searchAliases())) continue;

                    if (y + MODULE_ROW_H * scale >= clipY && y <= clipY + clipH) {
                        float rowH = MODULE_ROW_H * scale;
                        boolean hover = inside(mouseX, mouseY, pageX, y, listW, rowH);
                        float hoverAnim = panel.hoverAnim(entry.getId(), hover);
                        if (hover && panel.selected == null) {
                            captureHoverDescription(entry.getId(), entry.description(), panel.category);
                        }
                        renderModuleRowHover(panel, entry.getId(), pageX, y, listW, rowH,
                                mouseX, mouseY, alpha, hoverAnim);
                    }

                    y += MODULE_ROW_H * scale;
                    total += MODULE_ROW_H * scale;
                }

                LayoutRender2D.flushRenderer();
                panelShapeClip = ClipFunction.pushRoundedRectAnalyticRequired(
                        panel.x, panel.y, panel.w, panel.h, PANEL_RADIUS * scale);
                // Every standalone TextRenderer.end() is an execution boundary. Without this scope,
                // each visible module label splits otherwise compatible shape/text work into another
                // tiny mesh upload, render pass and pipeline round-trip. The complete row list shares
                // one scissor and one shape clip, so batching its foreground text preserves ordering.
                LayoutRender2D.beginTextBatch();
                try {
                    y = listY - panel.modulesSmoothScroll;
                    for (ModuleComponent.CardEntry entry : entries) {
                        if (!ClickGuiSearch.matches(entry.title(), entry.searchAliases())) continue;
                        if (y + MODULE_ROW_H * scale >= clipY && y <= clipY + clipH) {
                            renderModuleRow(panel, entry, pageX, y, listW, alpha,
                                    panel.hoverAnimValue(entry.getId()));
                        }
                        y += MODULE_ROW_H * scale;
                    }

                    // Enabled checkmarks do not overlap the row dividers. Emitting them after the
                    // geometry layer keeps exact visible ordering while preventing every SVG from
                    // splitting one compatible analytic geometry batch into another render pass.
                    y = listY - panel.modulesSmoothScroll;
                    for (ModuleComponent.CardEntry entry : entries) {
                        if (!ClickGuiSearch.matches(entry.title(), entry.searchAliases())) continue;
                        if (y + MODULE_ROW_H * scale >= clipY && y <= clipY + clipH) {
                            renderModuleRowCheck(panel, entry, pageX, y, listW, alpha);
                        }
                        y += MODULE_ROW_H * scale;
                    }
                } finally {
                    LayoutRender2D.endTextBatch();
                }
            } finally {
                LayoutRender2D.flushRenderer();
                if (panelShapeClip) ClipFunction.pop();
            }

            panel.maxModulesScroll = Math.max(0.0f, total - clipH);
            panel.modulesScroll = ScalarInterpolation.clampIeee(panel.modulesScroll, 0.0f, panel.maxModulesScroll);
            panel.modulesSmoothScroll = ScalarInterpolation.lerpClampedNativePrecision(panel.modulesSmoothScroll, panel.modulesScroll, 0.22f);
            panel.modulesSmoothScroll = ScalarInterpolation.snapWithinIeee(panel.modulesSmoothScroll, panel.modulesScroll, 0.05f);
        } finally {
            if (clipped) ScissorFunction.pop();
        }

        renderScrollbar(panel, panel.modulesSmoothScroll, panel.maxModulesScroll, clipY, clipH, alpha, mouseX, mouseY);
    }

    private void renderModuleRow(
            ModulesMenuPanel panel,
            ModuleComponent.CardEntry entry,
            float x,
            float y,
            float rowW,
            float alpha,
            float hoverAnim
    ) {
        float h = MODULE_ROW_H * scale;

        float enabled = panel.enabledAnim(entry.getId(), entry.enabled());

        String label = panel.bindingId != null && panel.bindingId.equals(entry.getId())
                ? bindingLabel(entry)
                : entry.title();

        boolean moduleListEdit = isModuleListEditHeld();
        String moduleListLabel = entry.shownInModuleList() ? "[ON]" : "[OFF]";
        float moduleListTextSize = 7.2f * scale;
        float moduleListTextW = moduleListEdit
                ? LayoutRender2D.textWidth(semibold, moduleListLabel, moduleListTextSize)
                : 0.0f;
        float moduleListW = moduleListEdit ? moduleListTextW + 3.0f * scale : 0.0f;
        float checkReserve = (6.0f + 12.0f * enabled) * scale;
        float moduleListX = x + rowW - checkReserve - moduleListW - 3.0f * scale;
        float moduleListY = y + middle(textHeight(semibold, moduleListTextSize), h) - 0.5f * scale;

        Module faultModule = ModulesMenuResolver.moduleById(entry.getId());
        boolean failed = entry.failed() || SettingErrorView.hasFailure(faultModule);
        int nameColor = failed ? withAlpha(0xFFFF7777,alpha) : mix(withAlpha(ModulesMenuStyle.textMuted(), alpha), withAlpha(ModulesMenuStyle.text(), alpha), 0.25f + 0.75f * enabled + 0.20f * hoverAnim);

        float nameX = x + (TEXT_LEFT_PADDING + 2.0f * enabled) * scale;
        float nameSize = 8.0f * scale;
        float nameY = y + middle(textHeight(regular, nameSize), h) - 0.5f * scale;
        float nameMaxW = moduleListEdit
                ? Math.max(12.0f * scale, moduleListX - nameX - 5.0f * scale)
                : Math.max(12.0f * scale, rowW - (nameX - x) - 18.0f * scale);

        String matchedAlias = panel.bindingId == null || !panel.bindingId.equals(entry.getId())
                ? ClickGuiSearch.matchingAlias(entry.searchAliases())
                : null;
        String aliasLabel = matchedAlias == null || matchedAlias.isBlank()
                ? null
                : "(aka " + matchedAlias + ")";

        if (failed) {
            SettingErrorView.warning(x+rowW-15f*scale,y+5f*scale,9f*scale,alpha);
        }
        renderModuleSearchTitle(label, aliasLabel, nameX, nameY, nameMaxW, nameSize, nameColor, alpha, hoverAnim);

        if (moduleListEdit) {
            int listColor = entry.shownInModuleList() ? ModulesMenuStyle.MODULE_LIST_ON : ModulesMenuStyle.MODULE_LIST_OFF;
            LayoutRender2D.drawText(semibold, moduleListLabel, moduleListX, moduleListY, moduleListTextSize, withAlpha(listColor, alpha), false);
        }

        int divider = withAlpha(ModulesMenuStyle.text(), alpha * 0.02f);
        LayoutRender2D.rect(x + 3.0f * scale, y + h, Math.max(1f, rowW - 6.0f * scale), 0.5f * scale, divider);

        panel.hits.add(new ModulesMenuPanel.ModuleHit(entry.getId(), x, y, rowW, h, entry.hasSettings(), entry.toggleable()));
    }

    private void renderModuleSearchTitle(
            String label,
            String aliasLabel,
            float x,
            float y,
            float maxW,
            float nameSize,
            int nameColor,
            float alpha,
            float hoverAnim
    ) {
        if (label == null) label = "";
        if (aliasLabel == null || aliasLabel.isBlank() || !ClickGuiSearch.hasQuery()) {
            String visible = LayoutRender2D.fitText(regular, label, nameSize, maxW);
            LayoutRender2D.drawText(regular, visible, x, y, nameSize, nameColor, false);
            return;
        }

        float gap = 3.0f * scale;
        float aliasSize = 6.15f * scale;
        float fullNameW = LayoutRender2D.textWidth(regular, label, nameSize);
        float fullAliasW = LayoutRender2D.textWidth(medium, aliasLabel, aliasSize);

        if (fullNameW + gap + fullAliasW <= maxW) {
            LayoutRender2D.drawText(regular, label, x, y, nameSize, nameColor, false);
            float aliasY = y + middle(textHeight(medium, aliasSize), textHeight(regular, nameSize)) + 0.15f * scale;
            int aliasColor = mix(
                    withAlpha(ModulesMenuStyle.textFaint(), alpha),
                    withAlpha(ModulesMenuStyle.textMuted(), alpha),
                    0.28f + 0.30f * hoverAnim
            );
            LayoutRender2D.drawText(medium, aliasLabel, x + fullNameW + gap, aliasY, aliasSize, aliasColor, false);
            return;
        }

        // Preserve the module's primary name first. Alias metadata is search-only and
        // receives a bounded share of the row so it cannot crowd the normal row affordances.
        float minNameBudget = Math.min(fullNameW, Math.max(25.0f * scale, maxW * 0.56f));
        float aliasBudget = Math.min(fullAliasW, Math.min(48.0f * scale, maxW - minNameBudget - gap));
        float aliasMinUseful = LayoutRender2D.textWidth(medium, "(aka x)", aliasSize);
        if (aliasBudget < aliasMinUseful) {
            String visible = LayoutRender2D.fitText(regular, label, nameSize, maxW);
            LayoutRender2D.drawText(regular, visible, x, y, nameSize, nameColor, false);
            return;
        }

        float nameBudget = Math.max(12.0f * scale, maxW - gap - aliasBudget);
        String visibleName = LayoutRender2D.fitText(regular, label, nameSize, nameBudget);
        String visibleAlias = LayoutRender2D.fitText(medium, aliasLabel, aliasSize, aliasBudget);
        float visibleNameW = LayoutRender2D.textWidth(regular, visibleName, nameSize);
        float aliasY = y + middle(textHeight(medium, aliasSize), textHeight(regular, nameSize)) + 0.15f * scale;
        int aliasColor = mix(
                withAlpha(ModulesMenuStyle.textFaint(), alpha),
                withAlpha(ModulesMenuStyle.textMuted(), alpha),
                0.28f + 0.30f * hoverAnim
        );

        LayoutRender2D.drawText(regular, visibleName, x, y, nameSize, nameColor, false);
        LayoutRender2D.drawText(medium, visibleAlias, x + visibleNameW + gap, aliasY, aliasSize, aliasColor, false);
    }

    private void renderModuleRowCheck(ModulesMenuPanel panel,
                                      ModuleComponent.CardEntry entry,
                                      float x,
                                      float y,
                                      float rowW,
                                      float alpha) {
        float enabled = panel.enabledAnimValue(entry.getId());
        if (SettingErrorView.hasFailure(ModulesMenuResolver.moduleById(entry.getId()))) return;
        // Fade all the way to zero: the previous 10% alpha floor made the icon
        // abruptly disappear when enabled dropped below the rendering threshold.
        int checkColor = withAlpha(ModulesMenuStyle.text(), alpha * enabled);
        if ((checkColor >>> 24) == 0) return;

        float check = 6.0f * scale;
        float checkX = x + rowW - 15.0f * scale - 2.0f * scale * enabled;
        float checkY = y + 7.0f * scale;
        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(
                "check",
                checkX,
                checkY,
                check,
                check,
                SvgRenderOptions.overrideColor(checkColor)
        ));
    }

    private void renderModuleRowHover(ModulesMenuPanel panel,
                                      String moduleId,
                                      float x,
                                      float y,
                                      float w,
                                      float h,
                                      float mouseX,
                                      float mouseY,
                                      float alpha,
                                      float hoverAnim) {
        if (hoverAnim <= 0.001f || alpha <= 0.001f) return;

        float rx = x + 3.0f * scale;
        float ry = y + 2.0f * scale;
        float rw = w - 6.0f * scale;
        float rh = h - 4.0f * scale;
        if (rw <= 0.5f || rh <= 0.5f) return;

        float clipTop = panel.y + (MODULE_HEADER_H + SEPARATOR_H) * scale;
        float clipBottom = panel.y + panel.h - 0.5f * scale;
        if (ry + rh <= clipTop || ry >= clipBottom) return;

        CombatantRenderSystem.ui().drawContext().submit(UiSurfaceEffectComponent.moduleCategorySurface(
                rx,
                ry,
                rw,
                rh,
                5.0f * scale,
                panel.x,
                panel.y,
                panel.w,
                panel.h,
                PANEL_RADIUS * scale,
                categoryEffectMode(panel.category),
                hoverAnim,
                categoryEffectTime(),
                mouseX,
                mouseY,
                moduleEffectSeed(moduleId),
                ModulesMenuStyle.categoryFxPrimary(panel.category, alpha),
                ModulesMenuStyle.categoryFxSecondary(panel.category, alpha),
                ModulesMenuStyle.categoryFxHighlight(panel.category, alpha),
                1.0f
        ));
    }

    private static int categoryEffectMode(ModulesMenuCategory category) {
        return switch (category) {
            case COMBAT -> 0;   // fire
            case MOVEMENT -> 1; // procedural ice wind / blizzard
            case VISUALS -> 2;  // rapidly growing faceted crystals
            case OTHER -> 3;    // procedural water
            case PLAYER -> 4;   // restrained pearlescent fallback for the remaining category
        };
    }

    private static float categoryEffectTime() {
        long nanos = System.nanoTime() % 120_000_000_000L;
        return nanos / 1_000_000_000.0f;
    }

    private static float moduleEffectSeed(String moduleId) {
        int hash = moduleId != null ? moduleId.hashCode() : 0x6D2B79F5;
        hash ^= hash >>> 16;
        return (hash & 0x00FFFFFF) / 16777215.0f;
    }

    private void captureHoverDescription(String id, String description, ModulesMenuCategory category) {
        if (id == null || id.isBlank() || description == null || description.isBlank()) return;
        frameHoverDescriptionId = id;
        frameHoverDescription = description;
        frameHoverDescriptionCategory = category;
    }

    private void updateHoverDescription(float dt) {
        boolean hasTarget = frameHoverDescription != null && !frameHoverDescription.isBlank();
        if (hasTarget && !frameHoverDescriptionId.equals(activeHoverDescriptionId)) {
            activeHoverDescriptionId = frameHoverDescriptionId;
            activeHoverDescription = frameHoverDescription;
            activeHoverDescriptionCategory = frameHoverDescriptionCategory;
            hoverDescriptionAnim = Math.min(hoverDescriptionAnim, 0.32f);
            hoverDescriptionMarqueeStartNanos = System.nanoTime();
        } else if (hasTarget) {
            activeHoverDescription = frameHoverDescription;
            activeHoverDescriptionCategory = frameHoverDescriptionCategory;
        }

        float target = hasTarget ? 1.0f : 0.0f;
        hoverDescriptionAnim = ScalarInterpolation.stepByRateIeee(
                hoverDescriptionAnim,
                target,
                dt,
                hasTarget ? 9.5f : 11.5f
        );
        hoverDescriptionAnim = ScalarInterpolation.snapWithinIeee(hoverDescriptionAnim, target, 0.008f);

        if (!hasTarget && hoverDescriptionAnim <= 0.001f) {
            activeHoverDescriptionId = null;
            activeHoverDescription = null;
            activeHoverDescriptionCategory = null;
            hoverDescriptionMarqueeStartNanos = 0L;
        }
    }

    private void renderHoverDescription() {
        if (comfortaa == null || activeHoverDescription == null || activeHoverDescription.isBlank()) return;
        float raw = ScalarInterpolation.clampUnitIeee(hoverDescriptionAnim);
        if (raw <= 0.001f) return;

        float alphaProgress = Easing.OUT_QUINT.applyClampedIeee(raw);
        float motionProgress = Easing.OUT_BACK.applyBackClampedIeee(raw, 0.72f);
        float alpha = alphaProgress * easeOutCubic(screenAnim);
        if (alpha <= 0.001f) return;

        float sizeScale = 0.965f + 0.035f * Math.max(0.0f, motionProgress);
        float fontSize = HOVER_DESCRIPTION_FONT * scale * sizeScale;
        float maxWidth = HOVER_DESCRIPTION_MAX_W * scale;
        String text = activeHoverDescription.trim();
        if (text.isBlank()) return;

        float fullTextW = LayoutRender2D.textWidth(comfortaa, text, fontSize);
        float textH = textHeight(comfortaa, fontSize);
        float viewW = Math.min(maxWidth, fullTextW);
        boolean marquee = fullTextW > maxWidth + 0.5f * scale;
        float minPanelY = Float.MAX_VALUE;
        for (ModulesMenuPanel panel : panels) minPanelY = Math.min(minPanelY, panel.y);
        if (!Float.isFinite(minPanelY)) return;

        float x = areaX + areaW * 0.5f - viewW * 0.5f;
        float y = minPanelY - textH - 10.0f * scale
                + (1.0f - motionProgress) * 5.5f * scale;
        y = Math.max(areaY + 2.0f * scale, y);

        int textColor = withAlpha(0xFFFFFFFF, Math.min(1.0f, alpha * 0.94f));

        if (!marquee) {
            renderHoverDescriptionText(
                    text, x, y, fontSize, textColor,
                    Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, 0.0f
            );
            return;
        }

        if (hoverDescriptionMarqueeStartNanos == 0L) {
            hoverDescriptionMarqueeStartNanos = System.nanoTime();
        }
        float speed = HOVER_DESCRIPTION_MARQUEE_SPEED * scale;
        float gap = HOVER_DESCRIPTION_MARQUEE_GAP * scale;
        float cycleDistance = fullTextW + gap;
        float moveDuration = speed <= 0.0f ? 0.0f : cycleDistance / speed;
        float cycleDuration = HOVER_DESCRIPTION_MARQUEE_PAUSE_SEC + moveDuration;
        float elapsed = (System.nanoTime() - hoverDescriptionMarqueeStartNanos) / 1_000_000_000.0f;
        float t = cycleDuration > 0.0f ? elapsed % cycleDuration : 0.0f;
        float offset = t <= HOVER_DESCRIPTION_MARQUEE_PAUSE_SEC
                ? 0.0f
                : -(t - HOVER_DESCRIPTION_MARQUEE_PAUSE_SEC) * speed;
        float fade = Math.min(viewW * 0.22f, HOVER_DESCRIPTION_FADE_W * scale);
        float clipLeft = x;
        float clipRight = x + viewW;

        boolean clipped = ScissorFunction.pushRaw(clipLeft, y, viewW, textH);
        try {
            renderHoverDescriptionText(
                    text, x + offset, y, fontSize, textColor,
                    clipLeft, clipRight, fade
            );
            if (cycleDistance > viewW * 0.5f) {
                renderHoverDescriptionText(
                        text, x + offset + cycleDistance, y, fontSize, textColor,
                        clipLeft, clipRight, fade
                );
            }
        } finally {
            if (clipped) ScissorFunction.pop();
        }
    }

    private void renderHoverDescriptionText(
            String text,
            float x,
            float y,
            float fontSize,
            int color,
            float clipLeft,
            float clipRight,
            float fadeWidth
    ) {
        comfortaa.beginSize(fontSize, false, false);
        try {
            comfortaa.renderQuadGradient(
                    text,
                    x,
                    y,
                    (index, codePoint, x0, y0, x1, y1, out) -> {
                        if (fadeWidth <= 0.0f || !Float.isFinite(clipLeft) || !Float.isFinite(clipRight)) {
                            out[0] = color;
                            out[1] = color;
                            out[2] = color;
                            out[3] = color;
                            return;
                        }

                        int leftColor = withAlpha(color, horizontalMarqueeFade((float) x0, clipLeft, clipRight, fadeWidth));
                        int rightColor = withAlpha(color, horizontalMarqueeFade((float) x1, clipLeft, clipRight, fadeWidth));
                        out[0] = leftColor;
                        out[1] = leftColor;
                        out[2] = rightColor;
                        out[3] = rightColor;
                    },
                    false
            );
        } finally {
            comfortaa.end();
        }
    }

    private static float horizontalMarqueeFade(float px, float left, float right, float fadeWidth) {
        if (fadeWidth <= 0.0f) return 1.0f;
        float leftAlpha = ScalarInterpolation.clampUnitIeee((px - left) / fadeWidth);
        float rightAlpha = ScalarInterpolation.clampUnitIeee((right - px) / fadeWidth);
        return Math.min(leftAlpha, rightAlpha);
    }

    private void renderSettingsPage(ModulesMenuPanel panel, float mouseX, float mouseY, float alpha) {
        if (alpha <= 0.001f) return;

        float pageX = panel.x + panel.w * (1.0f - panel.swap);
        float settingsPadLeft = 6.0f * scale;
        float settingsPadRight = 13.0f * scale;
        float settingsX = pageX + settingsPadLeft;
        float settingsW = Math.max(1.0f, panel.w - settingsPadLeft - settingsPadRight);
        float settingsTop = panel.y + (BASE_HEADER_H + SEPARATOR_H) * scale;
        float backRowY = panel.y + 28.0f * scale;
        float backRowH = 20.0f * scale;
        boolean pageClip = ScissorFunction.pushRaw(panel.x, panel.y, panel.w, panel.h);
        try {
            if (inside(mouseX, mouseY, pageX, backRowY, panel.w, backRowH)) {
                int hoverBg = withAlpha(ModulesMenuStyle.rowHover(), alpha);
                LayoutRender2D.roundedQuad(
                        pageX + 3.0f * scale,
                        backRowY + scale,
                        panel.w - 6.0f * scale,
                        backRowH - 2.0f * scale,
                        5.0f * scale,
                        hoverBg,
                        hoverBg,
                        hoverBg,
                        hoverBg
                );
            }

            String title = panel.selectedTitle == null ? "Settings" : panel.selectedTitle;
            title = LayoutRender2D.fitText(regular, title, 8.0f * scale, panel.w - 18.0f * scale);

            LayoutRender2D.drawText(
                    regular,
                    title,
                    pageX + TEXT_LEFT_PADDING * scale,
                    settingsTop + middle(textHeight(regular, 8.0f * scale), BASE_HEADER_H * scale) - scale,
                    8.0f * scale,
                    withAlpha(ModulesMenuStyle.text(), alpha),
                    false
            );

            float clipY = settingsTop + BASE_HEADER_H * scale;
            float clipH = panel.h - BASE_HEADER_H * 2.0f * scale - SEPARATOR_H * scale - 0.5f * scale - 5.0f * scale;

            boolean clipped = ScissorFunction.pushRaw(settingsX, clipY, settingsW, clipH);
            try {
                float y = clipY - panel.settingsSmoothScroll;
                float total = 0.0f;

                panel.previewHits.clear();
                for (var previewAction : ModulesMenuResolver.previewActions(panel.selected)) {
                    float actionH = 20.0f * scale;
                    float actionGap = 5.0f * scale;
                    float hitTop = Math.max(y, clipY);
                    float hitBottom = Math.min(y + actionH, clipY + clipH);
                    if (hitBottom > hitTop) {
                        panel.previewHits.add(new ModulesMenuPanel.PreviewHit(
                                previewAction.id(), settingsX, hitTop, settingsW, hitBottom - hitTop));
                    }
                    if (y + actionH >= clipY && y <= clipY + clipH) {
                        boolean hovered = inside(mouseX, mouseY, settingsX, y, settingsW, actionH);
                        float previewHover = panel.hoverAnim(PREVIEW_ACTION_HOVER_KEY + ":" + previewAction.id(), hovered);
                        int left = withAlpha(mix(ModulesMenuStyle.panelBgGlassDark(), ModulesMenuStyle.rowHover(), previewHover),
                                alpha * (0.72f + 0.20f * previewHover));
                        int right = withAlpha(mix(ModulesMenuStyle.panelStroke(), ModulesMenuStyle.categoryFxPrimary(panel.category, 1.0f), previewHover),
                                alpha * (0.46f + 0.08f * previewHover));
                        LayoutRender2D.roundedQuad(settingsX, y, settingsW, actionH, 6.0f * scale, left, right, right, left);
                        LayoutRender2D.roundedStrokeQuad(
                                settingsX, y, settingsW, actionH, 6.0f * scale, 0.45f * scale,
                                withAlpha(ModulesMenuStyle.textMuted(), alpha * 0.34f),
                                withAlpha(ModulesMenuStyle.text(), alpha * 0.18f),
                                withAlpha(ModulesMenuStyle.text(), alpha * 0.14f),
                                withAlpha(ModulesMenuStyle.textMuted(), alpha * 0.28f)
                        );
                        float icon = 7.0f * scale;
                        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of("combatant:svg/eye", settingsX + 8.0f * scale, y + (actionH - icon) * 0.5f, icon, icon,
                                SvgRenderOptions.overrideColor(withAlpha(ModulesMenuStyle.text(), alpha))));
                        String previewLabel = previewAction.label();
                        float previewSize = 7.2f * scale;
                        float previewWidth = Math.max(1.0f, settingsW - 28.0f * scale);
                        String previewKey = panel.selected + ":" + previewAction.id();
                        boolean labelHover = hovered && inside(mouseX, mouseY, settingsX, clipY, settingsW, clipH);
                        float marqueeSeconds = -1f;
                        if (labelHover && LayoutRender2D.textWidth(medium, previewLabel, previewSize) > previewWidth + 0.5f) {
                            long start = panel.previewMarqueeStarted.computeIfAbsent(previewKey, ignored -> System.nanoTime());
                            marqueeSeconds = Math.max(0f, (System.nanoTime() - start) * 1e-9f);
                        } else {
                            panel.previewMarqueeStarted.remove(previewKey);
                        }
                        LayoutRender2D.drawMarqueeText(medium, previewLabel,
                                settingsX + 19.0f * scale,
                                y + middle(textHeight(medium, previewSize), actionH),
                                previewSize, previewWidth,
                                withAlpha(ModulesMenuStyle.text(), alpha),
                                marqueeSeconds, 24.0f * scale, 16.0f * scale, 11.0f * scale);
                        if (hovered) SystemCursor.set(SystemCursor.CursorType.HAND);
                    } else {
                        panel.previewMarqueeStarted.remove(panel.selected + ":" + previewAction.id());
                    }
                    y += actionH + actionGap;
                    total += actionH + actionGap;
                }

                Module selectedModule = ModulesMenuResolver.moduleById(panel.selected);
                if (selectedModule != null) {
                    List<Setting> desired = SettingErrorView.withDiagnostics(selectedModule, ModuleSettings.get(selectedModule));
                    if (!panel.selectedSettings.equals(desired)) {
                        panel.selectedSettings.clear();
                        panel.selectedSettings.addAll(desired);
                    }
                }
                try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MODULES, scale)) {
                    total += renderSettingRows(
                            panel.selectedSettings,
                            panel.settingHits,
                            settingsX,
                            settingsW,
                            clipY,
                            clipH,
                            panel.settingsSmoothScroll,
                            mouseX,
                            mouseY,
                            SAFE_SETTING_RENDERER,
                            MODULE_SETTING_SCISSOR
                    );
                }

                panel.maxSettingsScroll = Math.max(0.0f, total - clipH);
                panel.settingsScroll = ScalarInterpolation.clampIeee(panel.settingsScroll, 0.0f, panel.maxSettingsScroll);
                panel.settingsSmoothScroll = ScalarInterpolation.lerpClampedNativePrecision(panel.settingsSmoothScroll, panel.settingsScroll, 0.20f);
                panel.settingsSmoothScroll = ScalarInterpolation.snapWithinIeee(panel.settingsSmoothScroll, panel.settingsScroll, 0.05f);
            } finally {
                if (clipped) ScissorFunction.pop();
            }

            renderScrollbar(panel, panel.settingsSmoothScroll, panel.maxSettingsScroll, clipY, clipH, alpha, mouseX, mouseY);
        } finally {
            if (pageClip) ScissorFunction.pop();
        }
    }

    private void renderSearchGlass(float alphaFactor) {
        if (searchAnim <= 0.001f) return;

        float alpha = easeOutCubic(screenAnim) * searchAnim * alphaFactor;
        if (alpha <= 0.001f) return;

        float radius = 6.0f * scale;
        LayoutRender2D.roundedSoftShadow(
                searchX, searchY, searchW, searchH, radius,
                12.0f * scale, 0.018f,
                withAlpha(ModulesMenuStyle.shadow(), alpha)
        );
        drawLiquidGlass(searchX, searchY, searchW, searchH, radius, alpha, ModulesMenuStyle.glass());
    }

    private void renderSearch(float mouseX, float mouseY) {
        if (searchAnim <= 0.001f && !ClickGuiSearch.isActive()) return;

        float alpha = easeOutCubic(screenAnim) * searchAnim;
        if (alpha <= 0.001f) return;

        float radius = 6.0f * scale;
        int veil = withAlpha(ModulesMenuStyle.panelBgGlassDark(), alpha * 0.72f);
        LayoutRender2D.roundedQuad(searchX, searchY, searchW, searchH, radius, veil, veil, veil, veil);

        String text = ClickGuiSearch.getText();
        String draw = text == null || text.isBlank() ? "Search..." : text;
        int color = text == null || text.isBlank() ? withAlpha(ModulesMenuStyle.textFaint(), alpha) : withAlpha(ModulesMenuStyle.text(), alpha);

        float tx = searchX + 8.0f * scale;
        float ty = searchY + middle(textHeight(regular, 8.0f * scale), searchH);
        boolean clip = ScissorFunction.pushRaw(tx, searchY, searchW - 16f * scale, searchH);
        if (ClickGuiSearch.getText().isEmpty() && !ClickGuiSearch.isActive()) {
            LayoutRender2D.drawText(regular, draw, tx, ty, 8f * scale, color, false);
        } else {
            ClickGuiSearch.editor().render(tx, ty, searchW - 16f * scale, searchH, regular, 8f * scale,
                    color, withAlpha(ModulesMenuStyle.themeAccent(), alpha * 0.55f), ClickGuiSearch.isActive());
        }
        if (clip) ScissorFunction.pop();
    }

    private void renderHints() {
        MainConfig config = MainConfig.get();
        if (!config.isClickGuiModulesHintsEnabled()) return;

        float alpha = easeOutCubic(screenAnim);
        ClickGuiHintOverlay.renderBottomLeft(
                areaX,
                areaY,
                areaW,
                areaH,
                scale,
                alpha,
                ClickGuiI18n.tr("clickgui.hints.modules.toggle", "LMB - toggle module"),
                ClickGuiI18n.tr("clickgui.hints.modules.settings", "RMB - settings"),
                ClickGuiI18n.tr("clickgui.hints.modules.module_list", "E - edit ModuleList"),
                ClickGuiI18n.tr("clickgui.hints.modules.search", "Ctrl+F - search"),
                ClickGuiI18n.tr("clickgui.hints.modules.close", "Esc - close ClickGui"),
                ClickGuiI18n.tr("clickgui.hints.modules.hide", "Alt+H - hide hints")
        );
    }

    private void drawLiquidGlass(float x, float y, float w, float h, float radius,
                                 float alpha, UiLiquidGlassMaterial material) {
        if (alpha <= 0.001f) return;

        float materialAlpha = ScalarInterpolation.clampIeee(alpha, 0.0f, 1.0f);
        CombatantRenderSystem.ui().drawContext().backdrop().withLiquidGlassBlurProfile(
                UiBlurQuality.LIQUID_GLASS,
                1.65f,
                () -> CombatantRenderSystem.ui().drawContext().backdrop().withLiquidGlassMaterial(climateGlass(material), () -> CombatantRenderSystem.ui().drawContext().submit(UiGlassComponent.liquidGlassRect(
                        x, y, w, h,
                        radius,
                        0xFFB4DBF3,
                        materialAlpha,
                        1.0f,
                        LiquidGlassPreset.HUD_LARGE
                )))
        );
    }

    private void drawCategoryIcon(ModulesMenuPanel panel, int color) {
        float icon = 8.0f * scale;
        float ix = panel.x + panel.w - 10.0f * scale - icon;
        float iy = panel.y + middle(icon, BASE_HEADER_H * scale) + 0.5f * scale;

        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(panel.category.icon(), ix, iy, icon, icon, SvgRenderOptions.overrideColor(color)));
    }

    private void renderScrollbar(ModulesMenuPanel panel, float scroll, float maxScroll, float clipY, float clipH, float alpha, float mouseX, float mouseY) {
        boolean settingsPage = panel.selected != null;
        if (maxScroll <= 0.5f) {
            if (settingsPage) {
                panel.settingsScrollbarX = panel.settingsScrollbarY = panel.settingsScrollbarW = panel.settingsScrollbarH = 0f;
            } else {
                panel.modulesScrollbarX = panel.modulesScrollbarY = panel.modulesScrollbarW = panel.modulesScrollbarH = 0f;
            }
            return;
        }

        float trackW = 2.5f * scale;
        float trackX = panel.x + panel.w - 5.0f * scale;
        float trackY = clipY + 5.0f * scale;
        float trackH = Math.max(1.0f, clipH - 10.0f * scale);

        int trackA = ModulesMenuStyle.scrollTrackA(alpha);
        int trackB = ModulesMenuStyle.scrollTrackB(alpha);
        int handleA = ModulesMenuStyle.scrollHandleA(alpha);
        int handleB = ModulesMenuStyle.scrollHandleB(alpha);

        boolean scrollbarHovered = inside(mouseX, mouseY, trackX - 3.0f * scale, trackY, trackW + 6.0f * scale, trackH);
        boolean scrollbarDragging = settingsPage ? panel.settingsScrollbarDragging : panel.modulesScrollbarDragging;
        if (scrollbarHovered || scrollbarDragging) {
            SystemCursor.set(SystemCursor.CursorType.SCROLL);
        }

        LayoutRender2D.roundedQuad(
                trackX,
                trackY,
                trackW,
                trackH,
                trackW * 0.5f,
                trackA,
                trackB,
                trackB,
                trackA
        );

        float handleH = Math.max(18.0f * scale, trackH * (trackH / (trackH + maxScroll)));
        float handleY = trackY + (trackH - handleH) * (scroll / Math.max(1.0f, maxScroll));
        if (settingsPage) {
            panel.settingsScrollbarX = trackX;
            panel.settingsScrollbarY = trackY;
            panel.settingsScrollbarW = trackW;
            panel.settingsScrollbarH = trackH;
            panel.settingsScrollbarHandleY = handleY;
            panel.settingsScrollbarHandleH = handleH;
        } else {
            panel.modulesScrollbarX = trackX;
            panel.modulesScrollbarY = trackY;
            panel.modulesScrollbarW = trackW;
            panel.modulesScrollbarH = trackH;
            panel.modulesScrollbarHandleY = handleY;
            panel.modulesScrollbarHandleH = handleH;
        }

        LayoutRender2D.roundedQuad(
                trackX,
                handleY,
                trackW,
                handleH,
                trackW * 0.5f,
                handleA,
                handleB,
                handleB,
                handleA
        );
    }

    private void ensureFonts() {
        long generation = Fonts.generation();
        if (fontGeneration != generation) {
            regular = null;
            medium = null;
            semibold = null;
            comfortaa = null;
            fontGeneration = generation;
        }
        if (regular == null)
            regular = BuiltinFontCatalog.ONEST_REGULAR.renderer(BuiltinFontCatalog.ONEST_REGULAR.renderer());
        if (medium == null) medium = BuiltinFontCatalog.ONEST_MEDIUM.renderer(regular);
        if (semibold == null) semibold = BuiltinFontCatalog.ONEST_BOLD.renderer(medium);
        if (comfortaa == null) comfortaa = regular;
    }

    private String bindingLabel(ModuleComponent.CardEntry entry) {
        String pending = ClickGuiRenderer.getPendingBindDisplay();
        if (pending != null) return pending;

        String bind = entry.bindLabel();
        return bind == null || bind.isBlank() ? "Binding..." : "Key: " + bind;
    }
}
