/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.module;

import combatant.client.config.MainConfig;
import combatant.client.features.gui.clickgui.ClickGuiSearch;
import combatant.client.features.gui.clickgui.settings.ModuleSettings;
import combatant.client.features.gui.clickgui.layout.screen.settings.SettingsGuiPalette;
import combatant.client.features.gui.clickgui.settings.Setting;
import combatant.client.features.gui.clickgui.settings.SettingErrorView;
import combatant.client.features.gui.clickgui.settings.SettingRenderContext;
import combatant.client.features.gui.clickgui.settings.SettingRenderSurface;
import combatant.client.features.gui.clickgui.sound.GuiSound;
import combatant.client.features.gui.clickgui.util.ClickGuiHintOverlay;
import combatant.client.features.gui.clickgui.util.ClickGuiI18n;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.draggable.DraggableHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.script.HudScriptLayouts;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleManager;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.features.theme.Theme;
import combatant.client.features.theme.Themes;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.runtime.animation.clock.FrameAnimationClock.VisualSource;
import combatant.client.util.FastFps;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.render.UiProjectionMode;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderContext;
import combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModule;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModuleHandle;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.helpers.ScissorFunction;
import combatant.client.render.helpers.SystemCursor;
import combatant.client.util.resources.asset.UiScriptAsset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;

// TODO: Replace hybrid script shell plus imperative setting rows with a single component composition. Remove SettingRow/SettingHit geometry, per-row renderSafely calls and manual input forwarding; preserve HUD preview mode, hints, transitions, anchor and settings ownership.
// TODO redesign visually
@UiScriptAsset("combatant:modules/clickgui/settings_panel")
public final class SettingsPanelComponent {
private static final float DROPDOWN_PANEL_W = 115.0f;
    private static final float DROPDOWN_PANEL_H = 240.0f;
    private static final float DROPDOWN_HEADER_H = 22.0f;
    private static final float DROPDOWN_SEPARATOR_H = 0.0f;
    private final List<Setting> settings = new ArrayList<>();
    private final ModuleRows moduleRows = new ModuleRows();

    /** Each open panel owns its last projection, including the transition out of failure. */
    public static final class ModuleRows {
        private Module owner;
        private long revision;
        private boolean diagnostic;

        public void refresh(Module module, List<Setting> rows) {
            if (module == null) return;
            long current = module.declarationRevision();
            boolean failed = ErrorHandler.hasActiveFailures() && ErrorHandler.failure(module) != null;
            if (owner == module && revision == current && diagnostic == failed) return;
            List<Setting> desired = SettingErrorView.withDiagnostics(module, ModuleSettings.get(module));
            if (!rows.equals(desired)) {
                rows.clear();
                rows.addAll(desired);
            }
            owner = module;
            revision = current;
            diagnostic = failed;
        }
    }
    private final List<SettingRow> rows = new ArrayList<>();
    private final List<SettingHit> hits = new ArrayList<>();
    private final SettingRenderSurface renderSurface;
    private final Minecraft mc = Minecraft.getInstance();
    private final UiScriptModuleHandle panelModuleHandle = HudScriptLayouts.handle(SettingsPanelComponent.class);
    private final CachedUiScriptRuntime panelRuntime = new CachedUiScriptRuntime(HudScriptLayouts.runtimeReporter());
    private String targetId = "";
    private String title = "Settings";
    private boolean hudContext = false;
    private boolean editorContext = false;
    private boolean openTarget = false;
    private float openAnim = 0f;
    private float panelHeight = 120f;
    private float scroll = 0f;
    private float smoothedScroll = 0f;
    private float closeHoverAnim = 0f;
    private boolean dragging = false;
    private float dragOffsetX = 0f;
    private float dragOffsetY = 0f;
    private boolean manualPos = false;
    private float manualX = 0f;
    private float manualY = 0f;
    private boolean limitedHeight = false;
    private float hudExtraTop = 0f;
    private float panelX;
    private float panelY;
    private float panelW;
    private float panelH;
    private float closeX;
    private float closeY;
    private float closeW;
    private float closeH;
    private float contentX;
    private float contentY;
    private float contentW;
    private float contentH;
    private float maxScroll;
    private float contentPadLeft;
    private float contentPadRight;
    private float pillX;
    private float pillY;
    private float pillW;
    private float pillH;
    private float pillActiveAnim = 1f;
    private boolean hintsVisible = true;
    private HudPreviewMode hudPreviewMode = HudPreviewMode.ONLY_CURRENT;
    private float lastSettingScale = 1.0f;
    private static final int HEX_CACHE_SIZE = 64;
    private static final Float CHROME_ANGLE = 90.0f;
    private static final char[] HEX_DIGITS = "0123456789ABCDEF".toCharArray();
    // The UiScript props factory is sampled synchronously by bakeTracked (it captures a
    // detached snapshot before dispatch and never retains the map), so one map can be
    // reused across frames; keys are inserted in the original order on first use.
    private final Map<String, Object> scriptedPanelProps = new LinkedHashMap<>(64);
    private final int[] hexCacheKeys = new int[HEX_CACHE_SIZE];
    private final String[] hexCacheValues = new String[HEX_CACHE_SIZE];
    private UiRenderContext scriptedPanelRenderContext;
    private ScriptedPanelPalette cachedScriptedPalette;
    private int cachedPaletteWindowBg;
    private int cachedPaletteWindowHeader;
    private int cachedPaletteSurface;
    private int cachedPaletteSurfaceHover;
    private int cachedPaletteAccent;
    private int cachedPaletteAccentSoft;
    private int cachedPaletteTextPrimary;
    private int cachedPaletteTextMuted;
    private int cachedPaletteWindowStroke;
    private int cachedPaletteStrokeSoft;
    private int cachedPaletteScrollTrack;
    private boolean cachedPaletteGradientEnabled;
    private int cachedPaletteGradientStart;
    private int cachedPaletteGradientEnd;
    private float cachedPaletteGradientAngle;
    public SettingsPanelComponent() {
        this(SettingRenderSurface.MODULES);
    }
    public SettingsPanelComponent(SettingRenderSurface renderSurface) {
        this.renderSurface = renderSurface == null ? SettingRenderSurface.SETTINGS : renderSurface;
    }

    public void setHintsVisible(boolean visible) {
        this.hintsVisible = visible;
    }

    private static boolean inside(float mx, float my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static boolean isHintToggle(int keyCode, int modifiers) {
        return keyCode == combatant.client.input.InputKeys.H && (modifiers & combatant.client.input.InputModifierMask.ALT) != 0;
    }

    public void open(String id, String title, List<Setting> source, boolean hudContext) {
        if (id == null) return;
        ClickGuiSearch.unfocus();
        moduleRows.owner = null;
        boolean soundOpen = !openTarget || !id.equals(targetId);
        resetHudPreview();
        this.targetId = id;
        this.title = title == null || title.isBlank() ? id : title;
        this.settings.clear();
        if (source != null) this.settings.addAll(source);
        this.hudContext = hudContext;
        this.editorContext = false;
        this.openTarget = true;
        this.scroll = 0f;
        this.smoothedScroll = 0f;
        this.closeHoverAnim = 0f;
        this.dragging = false;
        this.rows.clear();
        this.hits.clear();
        if (hudContext) {
            this.manualPos = false;
        }
        if (hudContext) {
            this.hudPreviewMode = HudPreviewMode.ONLY_CURRENT;
            this.pillActiveAnim = 1f;
            applyHudPreviewMode();
        }
        if (soundOpen) GuiSound.MODULE_OPEN.feedback();
    }

    public void openEditor(String id, String title, List<Setting> source) {
        open(id, title, source, false);
        this.editorContext = true;
        this.manualPos = false;
    }

    /** Width the panel renders with at {@code menuScale}; hosts that anchor it themselves use it to align the right edge. */
    public float panelWidth(float menuScale) {
        return DROPDOWN_PANEL_W * panelScale(menuScale);
    }

    /** Pins the panel's top-left corner as if the user had dragged it there; the next {@code open} resets it. */
    public void setAnchor(float x, float y) {
        this.manualPos = true;
        this.manualX = x;
        this.manualY = y;
    }

    public void close() {
        boolean soundClose = openTarget;
        openTarget = false;
        dragging = false;
        if (soundClose) GuiSound.MODULE_CLOSE.feedback();
    }

    public boolean isActive() {
        return openTarget || openAnim > 0.001f;
    }

    public boolean shouldMaskMenu() {
        return (hudContext || editorContext) && isActive();
    }

    public boolean containsPointer(float mx, float my) {
        return isActive() && inside(mx, my, panelX, panelY, panelW, panelH);
    }

    public boolean blocksMenuInput() {
        return (hudContext || editorContext) && (openTarget || openAnim > 0.35f);
    }

    public void render(float menuX, float menuY, float menuW, float menuH, float mx, float my) {
        render(menuX, menuY, menuW, menuH, mx, my, 345f);
    }

    public void render(float menuX, float menuY, float menuW, float menuH, float mx, float my, float width) {
        float dt = FastFps.frameTiming().visualDeltaSeconds(VisualSource.WALL);
        float openTargetValue = openTarget ? 1f : 0f;
        openAnim = ScalarInterpolation.stepByRateIeee(openAnim, openTargetValue, dt, openTarget ? 16f : 18f);
        openAnim = ScalarInterpolation.snapWithinIeee(openAnim, openTargetValue, 0.01f);
        float pillTarget = hudPreviewMode == HudPreviewMode.ALL_ENABLED ? 0f : 1f;
        pillActiveAnim = ScalarInterpolation.stepByRateIeee(pillActiveAnim, pillTarget, dt, 14f);
        pillActiveAnim = ScalarInterpolation.snapWithinIeee(pillActiveAnim, pillTarget, 0.002f);

        if (!openTarget && openAnim <= 0.001f) {
            openAnim = 0f;
            if (hudContext) {
                resetHudPreview();
                hudContext = false;
            }
            editorContext = false;
            return;
        }

        float panelScale = width / DROPDOWN_PANEL_W;
        lastSettingScale = settingScale(panelScale);
        buildRows(panelScale);

        float baseW = DROPDOWN_PANEL_W * panelScale;
        float baseX = menuX + menuW + 24f * panelScale;
        float baseY = menuY + 4f * panelScale;
        if (manualPos) {
            baseX = manualX;
            baseY = manualY;
        }
        hudExtraTop = hudContext ? 20f * panelScale : 0f;
        float targetH = ScalarInterpolation.clampIeee(
                totalRowsHeight() + (DROPDOWN_HEADER_H + DROPDOWN_SEPARATOR_H) * panelScale + 5f * panelScale + hudExtraTop,
                0f,
                DROPDOWN_PANEL_H * panelScale
        );
        panelHeight = ScalarInterpolation.stepByRateIeee(panelHeight, targetH, dt, 14f);
        panelHeight = ScalarInterpolation.snapWithinIeee(panelHeight, targetH, 0.25f);

        float distanceProgress = Easing.OUT_CUBIC.applyClampedIeee(openAnim);
        float fadeProgress = Easing.OUT_CUBIC.applyClampedIeee(openAnim);
        if (dragging) {
            manualPos = true;
            manualX = mx + dragOffsetX;
            manualY = my + dragOffsetY;
            panelX = manualX;
            panelY = manualY;
        } else {
            panelX = baseX;
            panelY = baseY;
        }
        panelW = baseW;
        panelH = panelHeight;
        limitedHeight = panelH >= (DROPDOWN_PANEL_H * panelScale - 0.25f * panelScale);
        SettingsGuiPalette palette = SettingsGuiPalette.at(panelX + panelW * 0.5f, panelY + panelH * 0.5f);

        try (RenderWarpStack.Scope lifecycleScope = pushLifecycleWarp(distanceProgress);
             var themeScope = Theme.at(panelX + panelW * 0.5f, panelY + panelH * 0.5f)) {
            closeW = 14f * panelScale;
            closeH = 12f * panelScale;
            closeX = panelX + panelW - closeW - 5.5f * panelScale;
            closeY = panelY + (DROPDOWN_HEADER_H * panelScale - closeH) * 0.5f;
            boolean closeHover = inside(mx, my, closeX, closeY, closeW, closeH);
            closeHoverAnim = ScalarInterpolation.stepByRateIeee(closeHoverAnim, closeHover ? 1f : 0f, dt, 10f);
            if (closeHoverAnim > 0.08f) SystemCursor.set(SystemCursor.CursorType.HAND);

            if (hudContext) updateHudModePillBounds(panelScale);

            float contentStartY = panelY + (DROPDOWN_HEADER_H + DROPDOWN_SEPARATOR_H) * panelScale;
            if (hudContext) {
                contentStartY += hudExtraTop;
            }

            contentPadLeft = 7f * panelScale;
            contentPadRight = 11f * panelScale;
            float contentClipInset = 3.0f * panelScale;
            contentX = panelX + contentPadLeft;
            contentY = contentStartY + contentClipInset;
            contentW = Math.max(1f, panelW - contentPadLeft - contentPadRight);
            contentH = Math.max(0f, panelY + panelH - contentY - 7.0f * panelScale);

            maxScroll = Math.max(0f, totalRowsHeight() - contentH);
            scroll = ScalarInterpolation.clampIeee(scroll, -maxScroll, 0f);
            smoothedScroll = ScalarInterpolation.stepByRateIeee(smoothedScroll, scroll, dt, 14f);
            smoothedScroll = ScalarInterpolation.snapWithinIeee(smoothedScroll, scroll, 0.1f);

            LayoutRender2D.flushRenderer();
            LayoutRender2D.drawBlur(panelX, panelY, panelW, panelH, 6f * panelScale,
                    0xFFFFFFFF, fadeProgress);
            LayoutRender2D.flushRenderer();
            renderScriptedPanel(panelScale, fadeProgress, mx, my, palette);

            int hitCount = 0;
            float rowsReveal = fadeProgress;
            boolean clipped = ScissorFunction.pushRaw(contentX, contentY, contentW, contentH);
            float fadeBottom = contentY + contentH;
            float baseFadeDepth = Math.min(contentH, 14f * panelScale);
            float remainingScroll = Math.max(0f, maxScroll + smoothedScroll);
            float activeFadeDepth = Math.min(baseFadeDepth, remainingScroll);
            float fadeStart = fadeBottom - activeFadeDepth;

            try {
            try (LayoutRender2D.VerticalAlphaFadeScope ignoredFade =
                         LayoutRender2D.pushBottomAlphaFade(fadeStart, fadeBottom)) {
                float y = contentY + smoothedScroll;
                for (SettingRow row : rows) {
                    float sh = row.height() * rowsReveal;
                    float gap = row.gap() * rowsReveal;
                    if (sh > 0.5f) {
                        SettingHit hit;
                        if (hitCount < hits.size()) {
                            hit = hits.get(hitCount);
                        } else {
                            hit = new SettingHit();
                            hits.add(hit);
                        }
                        hit.set(row.setting(), contentX, y, contentW, sh, row.scale());
                        hitCount++;
                        if (y + sh >= contentY - panelScale && y <= contentY + contentH + panelScale) {
                            float slide = (1f - row.anim()) * 6f * panelScale;
                            boolean itemClip = ScissorFunction.pushRaw(contentX, y, contentW, sh);
                            try {
                                try (SettingRenderContext.Scope ignored = SettingRenderContext.push(renderSurface, row.scale())) {
                                    row.setting().renderSafely(contentX, y + slide, contentW, mx, my);
                                }
                                LayoutRender2D.flushRenderer();
                            } finally {
                                if (itemClip) ScissorFunction.pop();
                            }
                        }
                    }
                    y += sh + gap;
                }
            }

            LayoutRender2D.flushRenderer();
            } finally {
                if (clipped) ScissorFunction.pop();
                if (hits.size() > hitCount) hits.subList(hitCount, hits.size()).clear();
            }

        }
        if (hintsVisible) {
            renderHudEditorHints(menuX, menuY, menuW, menuH, panelScale, fadeProgress);
            renderSettingsPanelHints(menuX, menuY, menuW, menuH, panelScale, fadeProgress);
        }
    }

    public boolean mouseClicked(float mx, float my, int button) {
        if (!isActive()) return false;
        if (openAnim <= 0.01f) return false;
        float panelScale = panelW / DROPDOWN_PANEL_W;

        if (button == combatant.client.input.InputKeys.MOUSE_LEFT && inside(mx, my, closeX, closeY, closeW, closeH)) {
            close();
            return true;
        }

        if (!inside(mx, my, panelX, panelY, panelW, panelH)) {
            return editorContext;
        }

        if (button == combatant.client.input.InputKeys.MOUSE_LEFT && inside(mx, my, panelX, panelY, panelW, DROPDOWN_HEADER_H * panelScale)) {
            dragging = true;
            dragOffsetX = panelX - mx;
            dragOffsetY = panelY - my;
            return true;
        }

        if (hudContext && button == combatant.client.input.InputKeys.MOUSE_LEFT && inside(mx, my, pillX, pillY, pillW, pillH)) {
            float half = pillW * 0.5f;
            hudPreviewMode = (mx < pillX + half) ? HudPreviewMode.ALL_ENABLED : HudPreviewMode.ONLY_CURRENT;
            applyHudPreviewMode();
            return true;
        }

        if (inside(mx, my, contentX, contentY, contentW, contentH)) {
            SettingHit target = null;
            for (SettingHit hit : hits) {
                if (inside(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) {
                    target = hit;
                    break;
                }
            }
            try (SettingRenderContext.Scope ignored = SettingRenderContext.push(renderSurface, target == null ? settingScale(panelScale) : target.scale())) {
                for (Setting setting : settings) {
                    if (target != null && target.setting() == setting) continue;
                    setting.mouseClickedOutsideSafely(mx, my, button);
                }
                if (target != null) {
                    if (!target.setting().isAvailable() && !combatant.client.runtime.error.ErrorHandler.blocked(target.setting())) {
                        return true;
                    }
                    target.setting().mouseClickedSafely(mx, my, button, target.x(), target.y(), target.w());
                    return true;
                }
            }
        } else {
            try (SettingRenderContext.Scope ignored = SettingRenderContext.push(renderSurface, settingScale(panelScale))) {
                for (Setting setting : settings) setting.mouseClickedOutsideSafely(mx, my, button);
            }
        }
        return true;
    }

    public boolean mouseReleased(float mx, float my, int button) {
        if (!isActive()) return false;
        if (button == combatant.client.input.InputKeys.MOUSE_LEFT) dragging = false;
        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(renderSurface, lastSettingScale)) {
            for (Setting setting : settings) {
                if (!setting.isAvailable()) continue;
                setting.mouseReleasedSafely(mx, my, button);
            }
        }
        return inside(mx, my, panelX, panelY, panelW, panelH);
    }

    public boolean mouseScrolled(float mx, float my, double amount) {
        if (!isActive()) return false;
        if (!limitedHeight) {
            return inside(mx, my, panelX, panelY, panelW, panelH);
        }
        if (!inside(mx, my, panelX, panelY, panelW, panelH)) {
            return hudContext || editorContext;
        }
        for (SettingHit hit : hits) {
            if (!inside(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) continue;
            if (!hit.setting().isAvailable()) return true;
            try (SettingRenderContext.Scope ignored = SettingRenderContext.push(renderSurface, hit.scale())) {
                if (hit.setting().mouseScrolledSafely(mx, my, amount)) return true;
            }
            break;
        }
        scroll += (float) (amount * 20f * Math.max(0.25f, lastSettingScale));
        return true;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!isActive()) return false;
        if (isHintToggle(keyCode, modifiers)) {
            MainConfig config = MainConfig.get();
            if (hudContext) {
                config.setClickGuiHudEditorHintsEnabled(!config.isClickGuiHudEditorHintsEnabled());
            } else {
                config.setClickGuiModulesHintsEnabled(!config.isClickGuiModulesHintsEnabled());
            }
            return true;
        }

        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(renderSurface, lastSettingScale)) {
            for (Setting setting : settings) {
                if (!setting.isAvailable()) continue;
                if (setting.keyPressedSafely(keyCode, scanCode, modifiers)) return true;
            }
        }
        if (keyCode == combatant.client.input.InputKeys.ESCAPE) {
            close();
            return true;
        }
        return false;
    }

    public boolean charTyped(char chr, int modifiers) {
        if (!isActive()) return false;
        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(renderSurface, lastSettingScale)) {
            for (Setting setting : settings) {
                if (!setting.isAvailable()) continue;
                if (setting.charTypedSafely(chr, modifiers)) return true;
            }
        }
        return false;
    }

    private void updateHudModePillBounds(float scale) {
        pillX = panelX + 7f * scale;
        pillY = panelY + DROPDOWN_HEADER_H * scale + 4f * scale;
        pillW = panelW - 14f * scale;
        pillH = 15f * scale;
    }

    private void renderHudEditorHints(float fallbackX, float fallbackY, float fallbackW, float fallbackH, float scale, float alpha) {
        MainConfig config = MainConfig.get();
        if (!hudContext || !config.isClickGuiHudEditorHintsEnabled()) return;

        float areaX = 0f;
        float areaY = 0f;
        float areaW = Math.max(1f, fallbackX + fallbackW);
        float areaH = Math.max(1f, fallbackY + fallbackH);
        if (mc != null && mc.getWindow() != null) {
            int screenW = mc.getWindow().getWidth();
            int screenH = mc.getWindow().getHeight();
            areaW = Math.max(1f, HudScale.virtualWidth(screenW, screenH));
            areaH = Math.max(1f, HudScale.virtualHeight(screenW, screenH));
        }

        ClickGuiHintOverlay.renderBottomLeft(
                areaX,
                areaY,
                areaW,
                areaH,
                scale,
                alpha,
                ClickGuiI18n.tr("clickgui.hints.hud.alt", "Alt - drag without widget linking"),
                ClickGuiI18n.tr("clickgui.hints.hud.close", "Esc - close editor"),
                ClickGuiI18n.tr("clickgui.hints.hud.hide", "Alt+H - hide hints")
        );
    }

    private void renderSettingsPanelHints(float fallbackX, float fallbackY, float fallbackW, float fallbackH, float scale, float alpha) {
        MainConfig config = MainConfig.get();
        if (hudContext || !isActive() || !config.isClickGuiModulesHintsEnabled()) return;

        float areaX = 0f;
        float areaY = 0f;
        float areaW = Math.max(1f, fallbackX + fallbackW);
        float areaH = Math.max(1f, fallbackY + fallbackH);
        if (mc != null && mc.getWindow() != null) {
            int screenW = mc.getWindow().getWidth();
            int screenH = mc.getWindow().getHeight();
            areaW = Math.max(1f, HudScale.virtualWidth(screenW, screenH));
            areaH = Math.max(1f, HudScale.virtualHeight(screenW, screenH));
        }

        ClickGuiHintOverlay.renderBottomLeft(
                areaX,
                areaY,
                areaW,
                areaH,
                scale,
                alpha,
                ClickGuiI18n.tr("clickgui.hints.settings_panel.change", "LMB - change focused setting"),
                ClickGuiI18n.tr("clickgui.hints.settings_panel.drag", "Drag header - move this panel"),
                ClickGuiI18n.tr("clickgui.hints.settings_panel.scroll", "Wheel - scroll settings"),
                ClickGuiI18n.tr("clickgui.hints.settings_panel.back", "Esc - back to category"),
                ClickGuiI18n.tr("clickgui.hints.settings_panel.hide", "Alt+H - hide hints")
        );
    }

    private void renderScriptedPanel(float scale,
                                     float alpha,
                                     float mouseX,
                                     float mouseY,
                                     SettingsGuiPalette palette) {
        if (panelW <= 0.5f || panelH <= 0.5f || alpha <= 0.001f) return;
        if (panelModuleHandle.isRuntimeBlocked() || mc == null || mc.getResourceManager() == null) return;

        HudScriptLayouts.pollReloadCombo(mc);
        if (panelModuleHandle.consumeChanged()) panelRuntime.reset();
        UiScriptModule module = ensurePanelModule();
        if (module == null) return;

        float segmentW = hudContext ? pillW * 0.5f : 0f;
        boolean enabledHover = hudContext && inside(mouseX, mouseY, pillX, pillY, segmentW, pillH);
        boolean onlyHover = hudContext && inside(mouseX, mouseY, pillX + segmentW, pillY, segmentW, pillH);
        Map<String, Object> props = panelTemplateProps(scale, alpha, enabledHover, onlyHover, palette);
        var commands = CombatantRenderSystem.ui().drawContext();
        var textRenderer = BuiltinFontCatalog.ONEST_REGULAR.renderer();
        UiRuntime runtime = panelRuntime.bakeTracked(
                panelModuleHandle,
                module,
                "settings-panel",
                panelW,
                panelH,
                textRenderer,
                panelX,
                panelY,
                panelW,
                panelH,
                () -> props
        );
        if (runtime == null) return;

        LayoutRender2D.flushRenderer();

        HudRenderUtil.drawHudShadow(
                commands,
                panelX, panelY, panelW, panelH,
                0.0f, Math.max(0.85f, scale * 0.72f),
                false, 46, alpha
        );

        // UiRenderContext is an immutable record consumed synchronously by render().
        UiRenderContext renderContext = scriptedPanelRenderContext;
        if (renderContext == null || renderContext.commands() != commands
                || renderContext.textRenderer() != textRenderer) {
            renderContext = new UiRenderContext(
                    commands,
                    textRenderer,
                    null,
                    0f,
                    UiProjectionMode.CURRENT,
                    1f
            );
            scriptedPanelRenderContext = renderContext;
        }
        runtime.render(renderContext);
        LayoutRender2D.flushRenderer();
    }

    private UiScriptModule ensurePanelModule() {
        if (!panelModuleHandle.ensureLoaded(mc.getResourceManager())) {
            HudScriptLayouts.reportLoadError(panelModuleHandle);
            return null;
        }
        panelModuleHandle.consumeChanged();
        return panelModuleHandle.module();
    }

    private Map<String, Object> panelTemplateProps(float scale,
                                                   float alpha,
                                                   boolean enabledHover,
                                                   boolean onlyHover,
                                                   SettingsGuiPalette palette) {
        Themes.Theme theme = Theme.theme();
        Themes.ThemeEntry entry = Theme.currentEntry();
        Themes.GradientSpec strokeGradient = entry == null ? null : entry.strokeGradient();
        refreshScriptedPalette(theme, strokeGradient, palette.panelScrollTrackA());
        ScriptedPanelPalette colors = cachedScriptedPalette;
        Map<String, Object> props = scriptedPanelProps;
        props.put("width", panelW);
        props.put("height", panelH);
        props.put("scale", scale);
        props.put("open", alpha);
        props.put("title", title);
        props.put("headerH", DROPDOWN_HEADER_H * scale);
        props.put("hudContext", hudContext);
        if (hudContext) {
            props.put("hudEnabledLabel", ClickGuiI18n.tr("clickgui.settings.panel.hud_enabled", "Enabled"));
            props.put("hudOnlyLabel", ClickGuiI18n.tr("clickgui.settings.panel.hud_only", "Only this"));
        }
        props.put("closeHover", closeHoverAnim);
        props.put("closeTint", cachedHex(SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(colors.textMuted, colors.textPrimary, closeHoverAnim * 0.62f), 222)));
        props.put("closeHoverBg", colors.closeHoverBg);
        props.put("hudMode", hudPreviewMode == HudPreviewMode.ONLY_CURRENT ? "only" : "enabled");
        props.put("pillProgress", Easing.IN_OUT_CUBIC.applyClampedIeee(pillActiveAnim));
        props.put("enabledHover", enabledHover);
        props.put("onlyHover", onlyHover);

        props.put("bodyA", colors.bodyA);
        props.put("bodyB", colors.bodyB);
        props.put("bodyAngle", CHROME_ANGLE);
        props.put("bodyGlintA", colors.bodyGlintA);
        props.put("bodyGlintB", colors.bodyGlintB);

        props.put("headerA", colors.headerA);
        props.put("headerB", colors.headerB);
        props.put("headerAngle", CHROME_ANGLE);
        props.put("headerGlintA", colors.headerGlintA);
        props.put("headerGlintB", colors.headerGlintB);

        props.put("strokeA", colors.strokeA);
        props.put("strokeB", colors.strokeB);
        props.put("strokeAngle", colors.strokeAngle);
        props.put("dividerA", colors.dividerA);
        props.put("dividerB", colors.dividerB);

        props.put("text", colors.text);
        props.put("muted", colors.muted);

        props.put("surfaceA", colors.surfaceA);
        props.put("surfaceB", colors.surfaceB);
        props.put("surfaceAngle", CHROME_ANGLE);
        props.put("activeA", colors.activeA);
        props.put("activeB", colors.activeB);
        props.put("activeAngle", CHROME_ANGLE);

        boolean scrollbarVisible = limitedHeight && maxScroll > 0f;
        float trackW = 1.5f * scale;
        float trackX = panelW - 4.5f * scale;
        float trackY = contentY - panelY + 5.0f * scale;
        float viewableH = Math.max(1f, contentH);
        float trackH = Math.max(8f * scale, viewableH - 10f * scale);
        float rowsH = Math.max(1f, totalRowsHeight());
        float handleH = Math.min(trackH, Math.max(18f * scale, (viewableH / rowsH) * trackH));
        float ratio = maxScroll <= 0f ? 0f : (-smoothedScroll / maxScroll);
        float handleY = trackY + (trackH - handleH) * ratio;
        props.put("scrollbarVisible", scrollbarVisible);
        props.put("scrollbarX", trackX);
        props.put("scrollbarY", trackY);
        props.put("scrollbarW", trackW);
        props.put("scrollbarH", trackH);
        props.put("scrollbarThumbY", handleY);
        props.put("scrollbarThumbH", handleH);
        props.put("scrollbarTrack", colors.scrollbarTrack);
        props.put("scrollbarThumbA", colors.scrollbarThumbA);
        props.put("scrollbarThumbB", colors.scrollbarThumbB);
        return props;
    }

    /** Theme palettes can animate between frames; cache the static color block by value, not identity. */
    private void refreshScriptedPalette(Themes.Theme theme, Themes.GradientSpec strokeGradient, int scrollTrack) {
        boolean gradientEnabled = strokeGradient != null && strokeGradient.enabled();
        int gradientStart = gradientEnabled ? strokeGradient.start() : 0;
        int gradientEnd = gradientEnabled ? strokeGradient.end() : 0;
        float gradientAngle = gradientEnabled ? strokeGradient.angleDeg() : 90.0f;
        if (cachedScriptedPalette != null
                && cachedPaletteWindowBg == theme.windowBg()
                && cachedPaletteWindowHeader == theme.windowHeader()
                && cachedPaletteSurface == theme.surface()
                && cachedPaletteSurfaceHover == theme.surfaceHover()
                && cachedPaletteAccent == theme.accent()
                && cachedPaletteAccentSoft == theme.accentSoft()
                && cachedPaletteTextPrimary == theme.textPrimary()
                && cachedPaletteTextMuted == theme.textMuted()
                && cachedPaletteWindowStroke == theme.windowStroke()
                && cachedPaletteStrokeSoft == theme.strokeSoft()
                && cachedPaletteScrollTrack == scrollTrack
                && cachedPaletteGradientEnabled == gradientEnabled
                && cachedPaletteGradientStart == gradientStart
                && cachedPaletteGradientEnd == gradientEnd
                && Float.floatToIntBits(cachedPaletteGradientAngle) == Float.floatToIntBits(gradientAngle)) {
            return;
        }
        cachedPaletteWindowBg = theme.windowBg();
        cachedPaletteWindowHeader = theme.windowHeader();
        cachedPaletteSurface = theme.surface();
        cachedPaletteSurfaceHover = theme.surfaceHover();
        cachedPaletteAccent = theme.accent();
        cachedPaletteAccentSoft = theme.accentSoft();
        cachedPaletteTextPrimary = theme.textPrimary();
        cachedPaletteTextMuted = theme.textMuted();
        cachedPaletteWindowStroke = theme.windowStroke();
        cachedPaletteStrokeSoft = theme.strokeSoft();
        cachedPaletteScrollTrack = scrollTrack;
        cachedPaletteGradientEnabled = gradientEnabled;
        cachedPaletteGradientStart = gradientStart;
        cachedPaletteGradientEnd = gradientEnd;
        cachedPaletteGradientAngle = gradientAngle;
        cachedScriptedPalette = buildScriptedPalette(theme, strokeGradient, gradientEnabled, scrollTrack);
    }

    private static ScriptedPanelPalette buildScriptedPalette(Themes.Theme theme,
                                                             Themes.GradientSpec strokeGradient,
                                                             boolean strokeGradientEnabled,
                                                             int scrollTrack) {
        // Same neutral chrome recipe as Inventory/Potions: window/header/surface/deep.
        // Do not spread the accent/card gradient across the whole panel material.
        int chromeAlpha = 184;
        int window = SettingsGuiPalette.withAlpha(theme.windowBg(), chromeAlpha);
        int header = SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(theme.windowHeader(), theme.surface(), 0.18f),
                Math.min(255, chromeAlpha + 14)
        );
        int surface = SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(theme.surface(), theme.windowBg(), 0.22f),
                Math.min(255, chromeAlpha + 6)
        );
        int deep = SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(theme.surface(), theme.windowHeader(), 0.42f),
                Math.min(255, chromeAlpha + 18)
        );

        int headerStart = SettingsGuiPalette.mix(header, window, 0.22f);
        int headerEnd = SettingsGuiPalette.mix(surface, header, 0.52f);
        int bodyStart = SettingsGuiPalette.mix(window, surface, 0.24f);
        int bodyEnd = SettingsGuiPalette.mix(deep, surface, 0.18f);
        float chromeAngle = 90.0f;

        int headerGlintStart = SettingsGuiPalette.withAlpha(theme.textPrimary(), 14);
        int headerGlintEnd = SettingsGuiPalette.withAlpha(theme.textPrimary(), 0);
        int bodyGlintStart = SettingsGuiPalette.withAlpha(theme.textPrimary(), 8);
        int bodyGlintEnd = SettingsGuiPalette.withAlpha(theme.textPrimary(), 0);

        int neutralStroke = SettingsGuiPalette.mix(theme.windowStroke(), theme.strokeSoft(), 0.18f);
        int rawStrokeStart = strokeGradientEnabled ? strokeGradient.start() : neutralStroke;
        int rawStrokeEnd = strokeGradientEnabled ? strokeGradient.end() : neutralStroke;
        float strokeAngle = strokeGradientEnabled ? strokeGradient.angleDeg() : chromeAngle;

        // Stroke can inherit the theme gradient, but most of its chroma is mixed back
        // into neutral chrome so the frame does not become a saturated accent cage.
        int strokeStart = SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(rawStrokeStart, neutralStroke, 0.78f), 70);
        int strokeEnd = SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(rawStrokeEnd, neutralStroke, 0.80f), 64);
        int dividerStart = SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(rawStrokeStart, neutralStroke, 0.84f), 52);
        int dividerEnd = SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(rawStrokeEnd, neutralStroke, 0.86f), 46);

        int selectorSurfaceStart = SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(theme.surface(), theme.windowBg(), 0.30f), 118);
        int selectorSurfaceEnd = SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(theme.surfaceHover(), theme.windowHeader(), 0.34f), 132);
        int selectorActiveStart = SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(theme.surfaceHover(), theme.accent(), 0.10f), 166);
        int selectorActiveEnd = SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(theme.surface(), theme.accentSoft(), 0.12f), 154);

        ScriptedPanelPalette colors = new ScriptedPanelPalette();
        colors.textMuted = theme.textMuted();
        colors.textPrimary = theme.textPrimary();
        colors.closeHoverBg = hex(SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(theme.surfaceHover(), theme.windowHeader(), 0.18f), 34));
        colors.bodyA = hex(bodyStart);
        colors.bodyB = hex(bodyEnd);
        colors.bodyGlintA = hex(bodyGlintStart);
        colors.bodyGlintB = hex(bodyGlintEnd);
        colors.headerA = hex(headerStart);
        colors.headerB = hex(headerEnd);
        colors.headerGlintA = hex(headerGlintStart);
        colors.headerGlintB = hex(headerGlintEnd);
        colors.strokeA = hex(strokeStart);
        colors.strokeB = hex(strokeEnd);
        colors.strokeAngle = strokeAngle;
        colors.dividerA = hex(dividerStart);
        colors.dividerB = hex(dividerEnd);
        colors.text = hex(SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(theme.textPrimary(), theme.accent(), 0.04f), 240));
        colors.muted = hex(SettingsGuiPalette.withAlpha(
                SettingsGuiPalette.mix(theme.textMuted(), theme.textPrimary(), 0.16f), 184));
        colors.surfaceA = hex(selectorSurfaceStart);
        colors.surfaceB = hex(selectorSurfaceEnd);
        colors.activeA = hex(selectorActiveStart);
        colors.activeB = hex(selectorActiveEnd);
        colors.scrollbarTrack = hex(SettingsGuiPalette.withAlpha(scrollTrack, 54));
        colors.scrollbarThumbA = hex(SettingsGuiPalette.withAlpha(strokeStart, 112));
        colors.scrollbarThumbB = hex(SettingsGuiPalette.withAlpha(strokeEnd, 104));
        return colors;
    }

    private static final class ScriptedPanelPalette {
        private int textMuted;
        private int textPrimary;
        private String closeHoverBg;
        private String bodyA;
        private String bodyB;
        private String bodyGlintA;
        private String bodyGlintB;
        private String headerA;
        private String headerB;
        private String headerGlintA;
        private String headerGlintB;
        private String strokeA;
        private String strokeB;
        private Float strokeAngle;
        private String dividerA;
        private String dividerB;
        private String text;
        private String muted;
        private String surfaceA;
        private String surfaceB;
        private String activeA;
        private String activeB;
        private String scrollbarTrack;
        private String scrollbarThumbA;
        private String scrollbarThumbB;
    }

    /** Direct %08X-equivalent encoding; String.format allocated a Formatter on every call. */
    static String hex(int argb) {
        char[] out = new char[9];
        out[0] = '#';
        for (int i = 0; i < 8; i++) {
            out[8 - i] = HEX_DIGITS[(argb >>> (i * 4)) & 0xF];
        }
        return new String(out);
    }

    private String cachedHex(int argb) {
        int slot = (argb ^ (argb >>> 16)) & (HEX_CACHE_SIZE - 1);
        String cached = hexCacheValues[slot];
        if (cached != null && hexCacheKeys[slot] == argb) return cached;
        String value = hex(argb);
        hexCacheKeys[slot] = argb;
        hexCacheValues[slot] = value;
        return value;
    }

    private void buildRows(float menuScale) {
        if (!hudContext && !editorContext) moduleRows.refresh(ModuleManager.get(targetId), settings);
        int rowCount = 0;
        for (Setting setting : settings) {
            float rowScale = settingScale(setting, menuScale);
            try (SettingRenderContext.Scope ignored = SettingRenderContext.push(renderSurface, rowScale)) {
                float anim = setting.updateVisibilitySafely();
                boolean targetVisible = setting.isVisibilityTargetVisibleSafely();
                if (!targetVisible && anim <= 0.01f) continue;
                float h = setting.getHeightSafely() * anim;
                float gap = 0f;
                SettingRow row;
                if (rowCount < rows.size()) {
                    row = rows.get(rowCount);
                } else {
                    row = new SettingRow();
                    rows.add(row);
                }
                row.set(setting, anim, h, gap, rowScale);
                rowCount++;
            }
        }
        if (rows.size() > rowCount) rows.subList(rowCount, rows.size()).clear();
    }

    private float totalRowsHeight() {
        float out = 0f;
        for (SettingRow row : rows) {
            out += row.height() + row.gap();
        }
        return out;
    }

    private void applyHudPreviewMode() {
        if (!hudContext) return;
        DraggableHudElement target = DraggableHudElementRegistry.getById(targetId);
        if (hudPreviewMode == HudPreviewMode.ONLY_CURRENT) {
            if (target != null) {
                target.setPreviewEnabled(true);
            }
            DraggableHudElementRegistry.setEditorWidgetId(targetId);
            DraggableHudElementRegistry.setForceVisible(true);
        } else {
            if (target != null) {
                target.setPreviewEnabled(false);
            }
            DraggableHudElementRegistry.setEditorWidgetId(null);
            DraggableHudElementRegistry.setForceVisible(true);
        }
    }

    private void resetHudPreview() {
        DraggableHudElement target = DraggableHudElementRegistry.getById(targetId);
        if (target != null) {
            target.setPreviewEnabled(false);
        }
        DraggableHudElementRegistry.setEditorWidgetId(null);
        DraggableHudElementRegistry.setForceVisible(false);
    }

    private float panelScale(float menuScale) {
        float base = Math.max(0.25f, menuScale);
        if (renderSurface != SettingRenderSurface.MODULES) return base;
        return ScalarInterpolation.clampIeee(base * 1.5f, 2.55f, 3.0f);
    }

    private float settingScale(float menuScale) {
        return Math.max(0.25f, menuScale);
    }

    private float settingScale(Setting setting, float menuScale) {
        return settingScale(menuScale);
    }

    private RenderWarpStack.Scope pushLifecycleWarp(float progress) {
        // Keep the editor panel spatially stable while it fades. Scaling a dense
        // settings list is visually noisy and also makes rounded clip edges swim.
        return RenderWarpStack.push(null);
    }

    private enum HudPreviewMode {
        ALL_ENABLED,
        ONLY_CURRENT
    }

    private static final class SettingRow {
        private Setting setting;
        private float anim;
        private float height;
        private float gap;
        private float scale;

        private void set(Setting setting, float anim, float height, float gap, float scale) {
            this.setting = setting;
            this.anim = anim;
            this.height = height;
            this.gap = gap;
            this.scale = scale;
        }

        private Setting setting() { return setting; }
        private float anim() { return anim; }
        private float height() { return height; }
        private float gap() { return gap; }
        private float scale() { return scale; }
    }

    private static final class SettingHit {
        private Setting setting;
        private float x;
        private float y;
        private float w;
        private float h;
        private float scale;

        private void set(Setting setting, float x, float y, float w, float h, float scale) {
            this.setting = setting;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.scale = scale;
        }

        private Setting setting() { return setting; }
        private float x() { return x; }
        private float y() { return y; }
        private float w() { return w; }
        private float h() { return h; }
        private float scale() { return scale; }
    }
}
