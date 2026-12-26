/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.modules;

import combatant.client.config.MainConfig;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.module.SettingsPanelComponent.ModuleRows;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.ClickGuiSearch;
import combatant.client.runtime.error.ErrorHandler;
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
    private long lastSearchQueryVersion = Long.MIN_VALUE;
    private long lastFilterVersion = Long.MIN_VALUE;
    private float searchX;
    private float searchY;
    private float searchW;
    private float searchH;
    private float searchClearX;
    private float searchClearY;
    private float searchClearW;
    private float searchClearH;
    private float filterBarX;
    private float filterBarY;
    private float filterBarW;
    private float filterBarH;
    private final float[] filterChipX = new float[3];
    private final float[] filterChipW = new float[3];
    private int lastTotalMatches = 0;
    private int focusedPanelIndex = -1;
    private int focusedRowIndex = -1;
    private boolean keyboardNavActive = false;
    private float lastPointerX = Float.NaN;
    private float lastPointerY = Float.NaN;
    private boolean suppressNextSlashChar = false;
    private Module focusedModule;
    private final java.util.IdentityHashMap<ModulesMenuPanel, ModuleRows> moduleRows = new java.util.IdentityHashMap<>();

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
        return renderSettingRows(settings, hits, settingsX, settingsW, clipY, clipH,
                scroll, 0.0f, mouseX, mouseY, renderer, scissor);
    }

    static float renderSettingRows(
            List<Setting> settings,
            List<ModulesMenuPanel.SettingHit> hits,
            float settingsX,
            float settingsW,
            float clipY,
            float clipH,
            float scroll,
            float topOffset,
            float mouseX,
            float mouseY,
            SettingRowRenderer renderer,
            SettingScissor scissor
    ) {
        float y = clipY - scroll + topOffset;
        float total = 0.0f;
        for (Setting setting : settings) {
            float vis = setting.updateVisibilitySafely();
            if (!setting.isVisibilityTargetVisibleSafely() && vis <= 0.01f) continue;

            float baseH = setting.getHeightSafely();
            float h = baseH * vis;
            if (h > 0.5f && settingRowIntersectsViewport(y, h, clipY, clipH)) {
                ModulesMenuPanel.SettingHit hit = ModulesMenuPanel.SettingHit.clipped(
                        setting, settingsX, y, settingsW, h, clipY, clipY + clipH);
                if (hit != null) {
                    hits.add(hit);
                }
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

        float searchBarGap = 6.0f * scale;
        searchW = 148.0f * scale;
        searchH = 19.0f * scale;
        filterBarW = 104.0f * scale;
        filterBarH = searchH;
        float combinedW = searchW + searchBarGap + filterBarW;
        searchX = areaX + areaW * 0.5f - combinedW * 0.5f;
        filterBarX = searchX + searchW + searchBarGap;

        float panelBottom = py + ph;
        float visibleSearchY = panelBottom + 6.0f * scale;
        float maxVisibleSearchY = areaY + areaH - searchH - 8.0f * scale;
        if (visibleSearchY > maxVisibleSearchY) {
            visibleSearchY = maxVisibleSearchY;
        }

        float hiddenSearchY = visibleSearchY + 12.0f * scale;
        searchY = ScalarInterpolation.lerpClampedNativePrecision(hiddenSearchY, visibleSearchY, searchAnim);
        filterBarY = searchY;
        float chipGap = 2.0f * scale;
        float chipW = (filterBarW - chipGap * 2.0f) / 3.0f;
        for (int i = 0; i < 3; i++) {
            filterChipX[i] = filterBarX + i * (chipW + chipGap);
            filterChipW[i] = chipW;
        }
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

        if (Float.isNaN(lastPointerX) || Float.isNaN(lastPointerY)) {
            lastPointerX = mouseX;
            lastPointerY = mouseY;
        } else if (Math.abs(mouseX - lastPointerX) > 1.0f || Math.abs(mouseY - lastPointerY) > 1.0f) {
            lastPointerX = mouseX;
            lastPointerY = mouseY;
            keyboardNavActive = false;
        }

        boolean searchMode = ClickGuiSearch.isActive() || ClickGuiSearch.hasCriteria();
        long currentQueryVersion = ClickGuiSearch.queryVersion();
        long currentFilterVersion = ClickGuiSearch.filterVersion();
        if (searchMode != lastSearchMode
                || currentQueryVersion != lastSearchQueryVersion
                || currentFilterVersion != lastFilterVersion) {
            for (ModulesMenuPanel panel : panels) {
                panel.modulesScroll = 0.0f;
                panel.modulesSmoothScroll = 0.0f;
                panel.maxModulesScroll = 0.0f;
                if (searchMode != lastSearchMode) {
                    panel.subcategoryContentAnim = 0.08f;
                }
            }
            lastSearchMode = searchMode;
            lastSearchQueryVersion = currentQueryVersion;
            lastFilterVersion = currentFilterVersion;
        }
        searchAnim = ScalarInterpolation.stepByRateIeee(searchAnim, searchMode ? 1.0f : 0.0f, dt, 10.0f);
        searchAnim = ScalarInterpolation.snapWithinIeee(searchAnim, searchMode ? 1.0f : 0.0f, 0.01f);

        layout(areaX, areaY, areaW, areaH);

        frameHoverDescriptionId = null;
        frameHoverDescription = null;
        frameHoverDescriptionCategory = null;
        lastTotalMatches = 0;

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

        if (button == combatant.client.input.InputKeys.MOUSE_LEFT && searchAnim > 0.2f) {
            if (ClickGuiSearch.hasQuery() && searchClearW > 0.0f
                    && inside(mouseX, mouseY, searchClearX, searchClearY, searchClearW, searchClearH)) {
                ClickGuiSearch.clearQuery();
                ClickGuiSearch.focus();
                return true;
            }
            if (inside(mouseX, mouseY, searchX, searchY, searchW, searchH)) {
                ClickGuiSearch.focus();
                float textAreaW = Math.max(12.0f * scale, searchW - (ClickGuiSearch.hasQuery() ? 42.0f : 28.0f) * scale);
                ClickGuiSearch.editor().layout(searchX + 8f * scale, textAreaW, regular, 8f * scale);
                ClickGuiSearch.editor().beginDrag(mouseX, false);
                return true;
            }
            if (inside(mouseX, mouseY, filterBarX, filterBarY, filterBarW, filterBarH)) {
                ClickGuiSearch.FilterMode[] modes = ClickGuiSearch.FilterMode.values();
                for (int i = 0; i < modes.length; i++) {
                    if (inside(mouseX, mouseY, filterChipX[i], filterBarY, filterChipW[i], filterBarH)) {
                        ClickGuiSearch.setFilterMode(modes[i]);
                        return true;
                    }
                }
                return true;
            }
        }

        for (ModulesMenuPanel panel : panels) {
            if (!inside(mouseX, mouseY, panel.x, panel.y, panel.w, panel.h)) continue;
            keyboardNavActive = false;
            focusedPanelIndex = panel.index;
            ClickGuiSearch.unfocus();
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
        boolean shift = (modifiers & combatant.client.input.InputModifierMask.SHIFT) != 0;

        if (shortcut && scanCode == 'f' && !anySettingsOpen()) {
            ClickGuiSearch.focus();
            keyboardNavActive = false;
            return true;
        }

        if (ClickGuiSearch.isActive()) {
            if (keyCode == combatant.client.input.InputKeys.ESCAPE) {
                if (ClickGuiSearch.hasCriteria()) {
                    // Preserve filtered results so the user can step through them or press Esc again to clear.
                    ClickGuiSearch.unfocus();
                } else {
                    ClickGuiSearch.deactivate();
                }
                return true;
            }
            if (keyCode == combatant.client.input.InputKeys.ENTER
                    || keyCode == combatant.client.input.InputKeys.KP_ENTER) {
                ClickGuiSearch.unfocus();
                focusFirstVisibleModule();
                return true;
            }
            if (keyCode == combatant.client.input.InputKeys.DOWN) {
                ClickGuiSearch.unfocus();
                focusFirstVisibleModule();
                return true;
            }
            if (keyCode == combatant.client.input.InputKeys.TAB) {
                ClickGuiSearch.cycleFilterMode();
                return true;
            }
            if (ClickGuiSearch.keyPressed(keyCode, scanCode, modifiers)) return true;
            return true;
        }

        if (!shortcut && !anySettingsOpen() && keyCode == combatant.client.input.InputKeys.SLASH) {
            ClickGuiSearch.focus();
            suppressNextSlashChar = true;
            keyboardNavActive = false;
            return true;
        }

        if (keyCode == combatant.client.input.InputKeys.ESCAPE) {
            ModulesMenuPanel nearest = nearestOpenSettingsPanel(ClickGuiRenderer.mouseX(), ClickGuiRenderer.mouseY());
            if (nearest != null) return nearest.keyPressed(keyCode, scanCode, modifiers);
            if (ClickGuiSearch.hasCriteria()) {
                ClickGuiSearch.deactivate();
                keyboardNavActive = false;
                return true;
            }
            if (keyboardNavActive) {
                keyboardNavActive = false;
                return true;
            }
        }

        if (anySettingsOpen()) {
            for (ModulesMenuPanel panel : panels) {
                if (panel.hasOpenSettings() && panel.keyPressed(keyCode, scanCode, modifiers)) return true;
            }
            return false;
        }

        if (handleKeyboardListNav(keyCode, shift)) return true;

        for (ModulesMenuPanel panel : panels) {
            if (panel.keyPressed(keyCode, scanCode, modifiers)) return true;
        }

        return false;
    }

    private boolean anySettingsOpen() {
        for (ModulesMenuPanel panel : panels) {
            if (panel.hasOpenSettings()) return true;
        }
        return false;
    }

    private List<Module> entriesForPanel(ModulesMenuPanel panel) {
        boolean globalSearch = ClickGuiSearch.isActive() || ClickGuiSearch.hasCriteria();
        return panel.rows.resolve(globalSearch ? null : panel.activeSubcategory());
    }

    private void focusFirstVisibleModule() {
        for (int i = 0; i < panels.size(); i++) {
            List<Module> list = entriesForPanel(panels.get(i));
            if (!list.isEmpty()) {
                focusedPanelIndex = i;
                focusedRowIndex = 0;
                focusedModule = list.getFirst();
                keyboardNavActive = true;
                ensureFocusedRowVisible();
                return;
            }
        }
    }

    private boolean handleKeyboardListNav(int keyCode, boolean shift) {
        if (panels.isEmpty()) return false;
        int panelCount = panels.size();
        if (keyCode == combatant.client.input.InputKeys.TAB) {
            int dir = shift ? -1 : 1;
            int start = focusedPanelIndex < 0 ? (dir > 0 ? -1 : 0) : focusedPanelIndex;
            int target = findNextPanelWithRows(start, dir, panelCount);
            if (target < 0) return false;
            focusedPanelIndex = target;
            List<Module> list = entriesForPanel(panels.get(target));
            focusedRowIndex = Math.max(0, Math.min(Math.max(0, focusedRowIndex), list.size() - 1));
            focusedModule = list.get(focusedRowIndex);
            keyboardNavActive = true;
            ensureFocusedRowVisible();
            return true;
        }
        if (keyCode == combatant.client.input.InputKeys.UP
                || keyCode == combatant.client.input.InputKeys.DOWN
                || keyCode == combatant.client.input.InputKeys.HOME
                || keyCode == combatant.client.input.InputKeys.END) {
            if (focusedPanelIndex < 0 || focusedPanelIndex >= panelCount) {
                focusFirstVisibleModule();
                return keyboardNavActive;
            }
            ModulesMenuPanel panel = panels.get(focusedPanelIndex);
            List<Module> list = entriesForPanel(panel);
            if (list.isEmpty()) {
                focusFirstVisibleModule();
                return keyboardNavActive;
            }
            reconcileFocus(list);
            keyboardNavActive = true;
            focusedRowIndex = stepFocusedIndex(focusedRowIndex, list.size(), keyCode);
            focusedModule = list.get(focusedRowIndex);
            ensureFocusedRowVisible();
            return true;
        }
        if (!keyboardNavActive || focusedPanelIndex < 0 || focusedPanelIndex >= panelCount) {
            return false;
        }
        ModulesMenuPanel panel = panels.get(focusedPanelIndex);
        List<Module> list = entriesForPanel(panel);
        reconcileFocus(list);
        if (!keyboardNavActive) return false;
        Module module = focusedModule;
        if (keyCode == combatant.client.input.InputKeys.SPACE
                || (keyCode == combatant.client.input.InputKeys.ENTER && !shift)
                || (keyCode == combatant.client.input.InputKeys.KP_ENTER && !shift)) {
            ModulesMenuResolver.toggleEntry(module.name());
            reconcileFocus(entriesForPanel(panel));
            return true;
        }
        if (keyCode == combatant.client.input.InputKeys.RIGHT
                || (keyCode == combatant.client.input.InputKeys.ENTER && shift)
                || (keyCode == combatant.client.input.InputKeys.KP_ENTER && shift)) {
            ClickGuiSearch.unfocus();
            panel.openSettings(module.name());
            return true;
        }
        return false;
    }

    static int findNextPanelWithRows(int current, int dir, int count, java.util.function.IntPredicate hasRows) {
        if (count <= 0) return -1;
        for (int step = 1; step <= count; step++) {
            int idx = Math.floorMod(current + dir * step, count);
            if (hasRows.test(idx)) return idx;
        }
        return -1;
    }

    private int findNextPanelWithRows(int current, int dir, int count) {
        return findNextPanelWithRows(current, dir, count, i -> !entriesForPanel(panels.get(i)).isEmpty());
    }

    static int stepFocusedIndex(int current, int size, int keyCode) {
        if (size <= 0) return -1;
        int clamped = Math.max(0, Math.min(current, size - 1));
        if (keyCode == combatant.client.input.InputKeys.HOME) return 0;
        if (keyCode == combatant.client.input.InputKeys.END) return size - 1;
        if (keyCode == combatant.client.input.InputKeys.UP) return clamped > 0 ? clamped - 1 : size - 1;
        if (keyCode == combatant.client.input.InputKeys.DOWN) return clamped + 1 < size ? clamped + 1 : 0;
        return clamped;
    }

    private void reconcileFocus(List<Module> rows) {
        if (!keyboardNavActive) return;
        if (focusedRowIndex >= 0 && focusedRowIndex < rows.size() && rows.get(focusedRowIndex) == focusedModule) return;
        focusedRowIndex = rows.indexOf(focusedModule);
        if (focusedRowIndex < 0) {
            focusedModule = null;
            keyboardNavActive = false;
        } else {
            ensureFocusedRowVisible();
        }
    }

    private void ensureFocusedRowVisible() {
        if (focusedPanelIndex < 0 || focusedPanelIndex >= panels.size()) return;
        ModulesMenuPanel panel = panels.get(focusedPanelIndex);
        float searchCollapse = Easing.OUT_CUBIC.applyClampedIeee(searchAnim);
        float moduleHeaderH = ScalarInterpolation.lerpClampedNativePrecision(MODULE_HEADER_H, BASE_HEADER_H, searchCollapse);
        float clipH = Math.max(1.0f, panel.h - (moduleHeaderH + SEPARATOR_H) * scale - 0.5f * scale);
        panel.ensureRowVisible(focusedRowIndex, MODULE_ROW_H * scale, clipH);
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
        if (suppressNextSlashChar && chr == '/') {
            suppressNextSlashChar = false;
            return true;
        }
        suppressNextSlashChar = false;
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
        lastSearchQueryVersion = Long.MIN_VALUE;
        lastFilterVersion = Long.MIN_VALUE;
        lastTotalMatches = 0;
        focusedPanelIndex = -1;
        focusedRowIndex = -1;
        focusedModule = null;
        moduleRows.clear();
        keyboardNavActive = false;
        suppressNextSlashChar = false;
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
        int muted = withAlpha(mix(ModulesMenuStyle.themeAccentSoft(), ModulesMenuStyle.text(), 0.42f), alpha);
        int split = withAlpha(ModulesMenuStyle.split(), alpha);
        int veil = withAlpha(ModulesMenuStyle.panelBgGlassDark(), alpha * 0.75f);
        int header = withAlpha(mix(ModulesMenuStyle.panelBgGlassDark(), ModulesMenuStyle.themeAccent(), 0.10f), alpha * 0.88f);
        LayoutRender2D.roundedQuad(panel.x, panel.y, panel.w, panel.h, PANEL_RADIUS * scale, header, header, veil, veil);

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
        boolean searchMode = ClickGuiSearch.isActive() || ClickGuiSearch.hasCriteria();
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

                int idleStart = withAlpha(buttonGradient.start(), Math.round(alpha * (22.0f + 32.0f * hover)));
                int idleEnd = withAlpha(buttonGradient.end(), Math.round(alpha * (16.0f + 30.0f * hover)));
                renderer.submit(UiBoxComponent.box(shape, UiPaint.linear(idleStart, idleEnd, gradientAngle, 0.0f)));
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

            int activeStart = withAlpha(buttonGradient.start(), Math.round(alpha * 155.0f));
            int activeEnd = withAlpha(buttonGradient.end(), Math.round(alpha * 125.0f));
            if (compoundComponent == null) compoundComponent = commands.component(UiCompoundSdf.class, UiPaint.class);
            commands.submit(compoundComponent.set(activeShape, UiPaint.linear(activeStart, activeEnd, gradientAngle, 0.0f))
                    .style(UiStroke.NONE, true));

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

            boolean globalSearch = ClickGuiSearch.isActive() || ClickGuiSearch.hasCriteria();
            List<Module> entries = panel.rows.resolve(globalSearch ? null : panel.activeSubcategory());
            if (panel.index == focusedPanelIndex) reconcileFocus(entries);
            lastTotalMatches += entries.size();
            float rowH = MODULE_ROW_H * scale;
            panel.maxModulesScroll = Math.max(0.0f, entries.size() * rowH - clipH);
            panel.modulesScroll = Math.min(panel.modulesScroll, panel.maxModulesScroll);
            panel.modulesSmoothScroll = Math.min(panel.modulesSmoothScroll, panel.maxModulesScroll);
            float origin = listY - panel.modulesSmoothScroll;
            float bottom = clipY + clipH;
            int first = Math.max(0, (int) Math.floor((clipY - origin) / rowH));
            int end = Math.min(entries.size(), (int) Math.ceil((bottom - origin) / rowH));
            boolean panelShapeClip = false;
            try {
                if (entries.isEmpty()) {
                    String emptyMsg = ClickGuiSearch.hasQuery()
                            ? ClickGuiI18n.tr("clickgui.modules.empty_search", "No matching modules")
                            : ClickGuiI18n.tr("clickgui.modules.empty_filter", "No modules match filter");
                    float emptySize = 6.6f * scale;
                    String fitted = LayoutRender2D.fitText(regular, emptyMsg, emptySize, Math.max(16.0f * scale, panel.w - 16.0f * scale));
                    float ew = LayoutRender2D.textWidth(regular, fitted, emptySize);
                    float eh = textHeight(regular, emptySize);
                    LayoutRender2D.drawText(regular, fitted,
                            pageX + (panel.w - ew) * 0.5f,
                            clipY + Math.max(10.0f * scale, (clipH - eh) * 0.38f),
                            emptySize,
                            withAlpha(ModulesMenuStyle.textFaint(), alpha),
                            false);
                }
                for (int i = first; i < end; i++) {
                    Module entry = entries.get(i);
                    float y = origin + i * rowH;
                    boolean hover = mouseY >= clipY && mouseY < bottom && inside(mouseX, mouseY, pageX, y, listW, rowH);
                    boolean kbFocus = keyboardNavActive && panel.index == focusedPanelIndex && i == focusedRowIndex;
                    float hoverAnim = panel.hoverAnim(entry.name(), hover || kbFocus);
                    if (hover && panel.selected == null) {
                        captureHoverDescription(entry.name(), entry.getDescription(), panel.category);
                    }
                    renderModuleRowHover(panel, entry.name(), pageX, y, listW, rowH, clipY,
                            mouseX, mouseY, alpha, hoverAnim);
                    if (kbFocus) {
                        LayoutRender2D.roundedStrokeQuad(
                                pageX + 3.0f * scale, y + 2.0f * scale,
                                listW - 6.0f * scale, rowH - 4.0f * scale,
                                5.0f * scale, 0.75f * scale,
                                withAlpha(ModulesMenuStyle.themeAccent(), alpha * 0.85f),
                                withAlpha(ModulesMenuStyle.themeAccentSoft(), alpha * 0.85f),
                                withAlpha(ModulesMenuStyle.themeAccentSoft(), alpha * 0.72f),
                                withAlpha(ModulesMenuStyle.themeAccent(), alpha * 0.72f));
                    }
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
                    boolean editList = isModuleListEditHeld();
                    for (int i = first; i < end; i++) {
                        Module entry = entries.get(i);
                        renderModuleRow(panel, entry, pageX, origin + i * rowH, listW, alpha,
                                panel.hoverAnimValue(entry.name()), clipY, bottom, editList);
                    }
                } finally {
                    LayoutRender2D.endTextBatch();
                }
            } finally {
                LayoutRender2D.flushRenderer();
                if (panelShapeClip) ClipFunction.pop();
            }

            float dt = ScalarInterpolation.clampIeee(FastFps.frameTiming().frameDeltaSeconds(), 0.0f, 0.1f);
            panel.modulesScroll = ScalarInterpolation.clampIeee(panel.modulesScroll, 0.0f, panel.maxModulesScroll);
            panel.modulesSmoothScroll = ScalarInterpolation.stepByRateIeee(panel.modulesSmoothScroll, panel.modulesScroll, dt, 14.9f);
            panel.modulesSmoothScroll = ScalarInterpolation.snapWithinIeee(panel.modulesSmoothScroll, panel.modulesScroll, 0.05f);
        } finally {
            if (clipped) ScissorFunction.pop();
        }

        renderScrollbar(panel, panel.modulesSmoothScroll, panel.maxModulesScroll, clipY, clipH, alpha, mouseX, mouseY);
    }

    private void renderModuleRow(
            ModulesMenuPanel panel,
            Module entry,
            float x,
            float y,
            float rowW,
            float alpha,
            float hoverAnim, float clipTop, float clipBottom, boolean moduleListEdit
    ) {
        float h = MODULE_ROW_H * scale;

        float enabled = panel.enabledAnim(entry.name(), entry.isEnabled());

        String label = panel.bindingId != null && panel.bindingId.equals(entry.name())
                ? bindingLabel(entry)
                : entry.getDisplayName();

        String moduleListLabel = entry.isShownInModuleList() ? "[ON]" : "[OFF]";
        float moduleListTextSize = 7.2f * scale;
        float moduleListTextW = moduleListEdit
                ? LayoutRender2D.textWidth(semibold, moduleListLabel, moduleListTextSize)
                : 0.0f;
        float moduleListW = moduleListEdit ? moduleListTextW + 3.0f * scale : 0.0f;
        float checkReserve = 18.0f * scale;
        float moduleListX = x + rowW - checkReserve - moduleListW - 3.0f * scale;
        float moduleListY = y + middle(textHeight(semibold, moduleListTextSize), h) - 0.5f * scale;

        boolean failed = SettingErrorView.hasFailure(entry);
        boolean isBinding = panel.bindingId != null && panel.bindingId.equals(entry.name());
        boolean showBindPill = !moduleListEdit && !isBinding && ModulesMenuResolver.isModuleBound(entry);
        String bindPillText = showBindPill ? entry.toggleBind().serialized() : null;
        float bindPillSize = 5.3f * scale;
        float bindPillPadX = 3.2f * scale;
        float bindPillW = 0.0f;
        float bindPillH = 9.0f * scale;
        if (bindPillText != null && !bindPillText.isBlank()) {
            float rawW = LayoutRender2D.textWidth(medium, bindPillText, bindPillSize) + bindPillPadX * 2.0f;
            float maxPillW = 30.0f * scale;
            bindPillW = Math.min(maxPillW, rawW);
            if (rawW > maxPillW) {
                bindPillText = LayoutRender2D.fitText(medium, bindPillText, bindPillSize, maxPillW - bindPillPadX * 2.0f);
            }
        }
        float bindPillX = x + rowW - checkReserve - bindPillW - 2.5f * scale;

        int nameColor = failed ? withAlpha(0xFFFF7777,alpha) : mix(withAlpha(ModulesMenuStyle.textMuted(), alpha), withAlpha(ModulesMenuStyle.text(), alpha), 0.25f + 0.75f * enabled + 0.20f * hoverAnim);

        if (enabled > 0.01f && !failed) {
            float railW = 1.6f * scale;
            float railH = Math.max(4.0f * scale, (h - 9.0f * scale) * enabled);
            int railTop = withAlpha(ModulesMenuStyle.themeAccent(), alpha * enabled * 0.92f);
            int railBot = withAlpha(ModulesMenuStyle.themeAccentSoft(), alpha * enabled * 0.78f);
            LayoutRender2D.roundedQuad(x + 3.2f * scale, y + (h - railH) * 0.5f, railW, railH,
                    railW * 0.5f, railTop, railTop, railBot, railBot);
        }

        float nameX = x + (TEXT_LEFT_PADDING + 2.0f * enabled) * scale;
        float nameSize = 8.0f * scale;
        float nameY = y + middle(textHeight(regular, nameSize), h) - 0.5f * scale;
        float nameMaxW = moduleListEdit
                ? Math.max(12.0f * scale, moduleListX - nameX - 5.0f * scale)
                : showBindPill
                ? Math.max(12.0f * scale, bindPillX - nameX - 3.0f * scale)
                : Math.max(12.0f * scale, rowW - (nameX - x) - 21.0f * scale);

        String matchedAlias = isBinding ? null : panel.rows.matchedAlias(entry);
        String aliasLabel = matchedAlias == null || matchedAlias.isBlank()
                ? null
                : "(aka " + matchedAlias + ")";

        if (failed) {
            SettingErrorView.warning(x + rowW - 15f * scale, y + 5f * scale, 9f * scale, alpha);
        } else {
            renderSwitch(x + rowW - 17f * scale, y + h * 0.5f, enabled, hoverAnim, alpha);
        }
        renderModuleSearchTitle(label, aliasLabel, nameX, nameY, nameMaxW, nameSize, nameColor, alpha, hoverAnim);

        if (showBindPill && bindPillW > 1.0f) {
            float py = y + (h - bindPillH) * 0.5f;
            int pillBg = withAlpha(ModulesMenuStyle.panelStroke(), alpha * (0.48f + 0.16f * hoverAnim));
            int pillBorder = withAlpha(ModulesMenuStyle.textMuted(), alpha * 0.24f);
            LayoutRender2D.roundedQuad(bindPillX, py, bindPillW, bindPillH, 3.0f * scale, pillBg, pillBg, pillBg, pillBg);
            LayoutRender2D.roundedStrokeQuad(bindPillX, py, bindPillW, bindPillH, 3.0f * scale, 0.35f * scale,
                    pillBorder, pillBorder, pillBorder, pillBorder);
            float btW = LayoutRender2D.textWidth(medium, bindPillText, bindPillSize);
            float btY = py + middle(textHeight(medium, bindPillSize), bindPillH);
            LayoutRender2D.drawText(medium, bindPillText, bindPillX + (bindPillW - btW) * 0.5f, btY,
                    bindPillSize, withAlpha(ModulesMenuStyle.textMuted(), alpha * (0.78f + 0.22f * hoverAnim)), false);
        }

        if (moduleListEdit) {
            int listColor = entry.isShownInModuleList() ? ModulesMenuStyle.MODULE_LIST_ON : ModulesMenuStyle.MODULE_LIST_OFF;
            LayoutRender2D.drawText(semibold, moduleListLabel, moduleListX, moduleListY, moduleListTextSize, withAlpha(listColor, alpha), false);
        }

        int divider = withAlpha(ModulesMenuStyle.text(), alpha * 0.02f);
        LayoutRender2D.rect(x + 3.0f * scale, y + h, Math.max(1f, rowW - 6.0f * scale), 0.5f * scale, divider);

        var hit = ModulesMenuPanel.ModuleHit.clipped(entry.name(), x, y, rowW, h, clipTop, clipBottom,
                !ErrorHandler.blocked(entry));
        if (hit != null) panel.hits.add(hit);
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

    private void renderSwitch(float x, float centerY, float enabled, float hover, float alpha) {
        float width = 12.0f * scale;
        float height = 6.5f * scale;
        float inset = scale;
        float knob = height - 2 * inset;
        int idle = withAlpha(ModulesMenuStyle.textMuted(), 0.27f + 0.18f * hover);
        int left = withAlpha(mix(idle, ModulesMenuStyle.themeAccent(), enabled), alpha);
        int right = withAlpha(mix(idle, ModulesMenuStyle.themeAccentSoft(), enabled), alpha);
        LayoutRender2D.roundedQuad(x, centerY - height * 0.5f, width, height, height * 0.5f, left, right, right, left);
        int thumb = withAlpha(ModulesMenuStyle.text(), alpha * (0.70f + 0.30f * enabled));
        LayoutRender2D.roundedQuad(x + inset + enabled * (width - height), centerY - knob * 0.5f,
                knob, knob, knob * 0.5f, thumb, thumb, thumb, thumb);
    }

    private void renderModuleRowHover(ModulesMenuPanel panel,
                                      String moduleId,
                                      float x,
                                      float y,
                                      float w,
                                      float h,
                                      float clipTop,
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

            String title = panel.selectedTitle == null ? ClickGuiI18n.tr("clickgui.modules.settings_title", "Settings") : panel.selectedTitle;
            boolean backHover = inside(mouseX, mouseY, pageX, backRowY, panel.w, backRowH);
            if (backHover) SystemCursor.set(SystemCursor.CursorType.HAND);
            float backIcon = 7.0f * scale;
            float backIconX = pageX + 7.2f * scale - (backHover ? 0.6f * scale : 0.0f);
            float backIconY = settingsTop + middle(backIcon, BASE_HEADER_H * scale) - 0.5f * scale;
            CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of("chevron-left",
                    backIconX, backIconY, backIcon, backIcon,
                    SvgRenderOptions.overrideColor(withAlpha(backHover ? ModulesMenuStyle.text() : ModulesMenuStyle.textMuted(), alpha))));
            title = LayoutRender2D.fitText(regular, title, 8.0f * scale, panel.w - 26.0f * scale);

            LayoutRender2D.drawText(
                    regular,
                    title,
                    pageX + 16.0f * scale,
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

                moduleRows.computeIfAbsent(panel, ignored -> new ModuleRows())
                        .refresh(ModulesMenuResolver.moduleById(panel.selected), panel.selectedSettings);
                try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MODULES, scale)) {
                    total += renderSettingRows(
                            panel.selectedSettings,
                            panel.settingHits,
                            settingsX,
                            settingsW,
                            clipY,
                            clipH,
                            panel.settingsSmoothScroll,
                            total,
                            mouseX,
                            mouseY,
                            SAFE_SETTING_RENDERER,
                            MODULE_SETTING_SCISSOR
                    );
                }

                float dt = ScalarInterpolation.clampIeee(FastFps.frameTiming().frameDeltaSeconds(), 0.0f, 0.1f);
                panel.maxSettingsScroll = Math.max(0.0f, total - clipH);
                panel.settingsScroll = ScalarInterpolation.clampIeee(panel.settingsScroll, 0.0f, panel.maxSettingsScroll);
                panel.settingsSmoothScroll = ScalarInterpolation.stepByRateIeee(panel.settingsSmoothScroll, panel.settingsScroll, dt, 13.4f);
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
        LayoutRender2D.roundedSoftShadow(
                filterBarX, filterBarY, filterBarW, filterBarH, radius,
                10.0f * scale, 0.015f,
                withAlpha(ModulesMenuStyle.shadow(), alpha)
        );
        drawLiquidGlass(filterBarX, filterBarY, filterBarW, filterBarH, radius, alpha, ModulesMenuStyle.glass());
    }

    private void renderSearch(float mouseX, float mouseY) {
        if (searchAnim <= 0.001f && !ClickGuiSearch.isActive() && !ClickGuiSearch.hasCriteria()) return;

        float alpha = easeOutCubic(screenAnim) * searchAnim;
        if (alpha <= 0.001f) return;

        float radius = 6.0f * scale;
        int veil = withAlpha(ModulesMenuStyle.panelBgGlassDark(), alpha * 0.72f);
        LayoutRender2D.roundedQuad(searchX, searchY, searchW, searchH, radius, veil, veil, veil, veil);
        int border = withAlpha(ClickGuiSearch.isActive() ? ModulesMenuStyle.themeAccent() : ModulesMenuStyle.panelStroke(),
                alpha * (ClickGuiSearch.isActive() ? 0.65f : 0.45f));
        LayoutRender2D.roundedStrokeQuad(searchX, searchY, searchW, searchH, radius, 0.45f * scale, border, border, border, border);

        String text = ClickGuiSearch.getText();
        boolean hasQuery = text != null && !text.isBlank();
        String draw = !hasQuery ? ClickGuiI18n.tr("clickgui.modules.search_placeholder", "Search...") : text;
        int color = !hasQuery ? withAlpha(ModulesMenuStyle.textFaint(), alpha) : withAlpha(ModulesMenuStyle.text(), alpha);

        float rightReserve = 8.0f * scale;
        if (hasQuery) {
            searchClearW = 14.0f * scale;
            searchClearH = searchH;
            searchClearX = searchX + searchW - searchClearW - 2.0f * scale;
            searchClearY = searchY;
            rightReserve += searchClearW;
            boolean clearHover = inside(mouseX, mouseY, searchClearX, searchClearY, searchClearW, searchClearH);
            if (clearHover) SystemCursor.set(SystemCursor.CursorType.HAND);
            float iconSize = 6.2f * scale;
            CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of("x",
                    searchClearX + (searchClearW - iconSize) * 0.5f,
                    searchClearY + (searchClearH - iconSize) * 0.5f,
                    iconSize, iconSize,
                    SvgRenderOptions.overrideColor(withAlpha(clearHover ? ModulesMenuStyle.text() : ModulesMenuStyle.textMuted(), alpha))));
        } else {
            searchClearW = 0.0f;
        }

        if (ClickGuiSearch.hasCriteria()) {
            String countLabel = ClickGuiI18n.tr("clickgui.modules.search_matches", "%d found", lastTotalMatches);
            float countSize = 5.4f * scale;
            float countW = LayoutRender2D.textWidth(medium, countLabel, countSize);
            float countX = searchX + searchW - rightReserve - countW - 1.5f * scale;
            float countY = searchY + middle(textHeight(medium, countSize), searchH);
            LayoutRender2D.drawText(medium, countLabel, countX, countY, countSize,
                    withAlpha(lastTotalMatches == 0 ? 0xFFFF8888 : ModulesMenuStyle.textFaint(), alpha), false);
            rightReserve += countW + 4.5f * scale;
        }

        float tx = searchX + 8.0f * scale;
        float textW = Math.max(12.0f * scale, searchW - 8.0f * scale - rightReserve);
        float ty = searchY + middle(textHeight(regular, 8.0f * scale), searchH);
        boolean clip = ScissorFunction.pushRaw(tx, searchY, textW, searchH);
        if (ClickGuiSearch.getText().isEmpty() && !ClickGuiSearch.isActive()) {
            LayoutRender2D.drawText(regular, draw, tx, ty, 8f * scale, color, false);
        } else {
            ClickGuiSearch.editor().render(tx, ty, textW, searchH, regular, 8f * scale,
                    color, withAlpha(ModulesMenuStyle.themeAccent(), alpha * 0.55f), ClickGuiSearch.isActive());
        }
        if (clip) ScissorFunction.pop();

        // Quick-filter pills: All / Active / Bound
        LayoutRender2D.roundedQuad(filterBarX, filterBarY, filterBarW, filterBarH, radius, veil, veil, veil, veil);
        LayoutRender2D.roundedStrokeQuad(filterBarX, filterBarY, filterBarW, filterBarH, radius, 0.45f * scale,
                withAlpha(ModulesMenuStyle.panelStroke(), alpha * 0.45f),
                withAlpha(ModulesMenuStyle.panelStroke(), alpha * 0.45f),
                withAlpha(ModulesMenuStyle.panelStroke(), alpha * 0.45f),
                withAlpha(ModulesMenuStyle.panelStroke(), alpha * 0.45f));
        ClickGuiSearch.FilterMode activeMode = ClickGuiSearch.filterMode();
        ClickGuiSearch.FilterMode[] modes = ClickGuiSearch.FilterMode.values();
        float chipFont = 5.8f * scale;
        for (int i = 0; i < modes.length; i++) {
            float cx = filterChipX[i];
            float cw = filterChipW[i];
            boolean active = modes[i] == activeMode;
            boolean hovered = inside(mouseX, mouseY, cx, filterBarY, cw, filterBarH);
            if (hovered) SystemCursor.set(SystemCursor.CursorType.HAND);
            if (active || hovered) {
                float pad = 1.6f * scale;
                int bg = active
                        ? withAlpha(mix(ModulesMenuStyle.themeAccent(), ModulesMenuStyle.themeAccentSoft(), 0.35f), alpha * 0.48f)
                        : withAlpha(ModulesMenuStyle.rowHover(), alpha * 0.90f);
                LayoutRender2D.roundedQuad(cx + pad * 0.5f, filterBarY + pad, cw - pad, filterBarH - pad * 2.0f,
                        radius - 1.5f * scale, bg, bg, bg, bg);
            }
            String chipLabel = switch (modes[i]) {
                case ALL -> ClickGuiI18n.tr("clickgui.modules.filter.all", "All");
                case ENABLED -> ClickGuiI18n.tr("clickgui.modules.filter.enabled", "Active");
                case BOUND -> ClickGuiI18n.tr("clickgui.modules.filter.bound", "Bound");
            };
            String fitted = LayoutRender2D.fitText(medium, chipLabel, chipFont, Math.max(8.0f * scale, cw - 3.0f * scale));
            float lw = LayoutRender2D.textWidth(medium, fitted, chipFont);
            float ly = filterBarY + middle(textHeight(medium, chipFont), filterBarH);
            LayoutRender2D.drawText(medium, fitted, cx + (cw - lw) * 0.5f, ly, chipFont,
                    withAlpha(active ? ModulesMenuStyle.text() : ModulesMenuStyle.textMuted(), alpha * (active ? 1.0f : hovered ? 0.92f : 0.72f)), false);
        }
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

    private String bindingLabel(Module entry) {
        String pending = ClickGuiRenderer.getPendingBindDisplay();
        if (pending != null) return pending;

        String bind = entry.toggleBind() == null ? "" : entry.toggleBind().serialized();
        return bind == null || bind.isBlank() ? "Binding..." : "Key: " + bind;
    }
}
