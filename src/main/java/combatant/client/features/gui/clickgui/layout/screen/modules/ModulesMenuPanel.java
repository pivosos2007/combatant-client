/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.modules;

import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.settings.Setting;
import combatant.client.features.gui.clickgui.settings.SettingRenderContext;
import combatant.client.features.gui.clickgui.settings.SettingRenderSurface;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.features.module.ModuleSubcategoryDefinition;
import combatant.client.render.engine.ui.material.UiLiquidGlassMaterial;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// TODO: Retain category/subcategory, selected module and settings navigation state only. Replace ModuleHit/SettingHit/SubcategoryHit lists, scrollbars, drag handlers and hover/enabled animation maps with runtime components and keyed state.
final class ModulesMenuPanel {
    final ModulesMenuCategory category;
    final int index;
    final ModulesMenuResolver.Rows rows;
    UiLiquidGlassMaterial glass;
    final List<ModuleHit> hits = new ArrayList<>();
    final List<SettingHit> settingHits = new ArrayList<>();
    final List<SubcategoryHit> subcategoryHits = new ArrayList<>();
    final Map<String, Float> enabledAnim = new HashMap<>();
    final Map<String, Float> subcategoryHoverAnim = new HashMap<>();
    final Map<String, Float> hoverAnim = new HashMap<>();
    final List<Setting> selectedSettings = new ArrayList<>();

    float x;
    float y;
    float w;
    float h;

    float modulesScroll;
    float modulesSmoothScroll;
    float maxModulesScroll;
    float modulesScrollbarX, modulesScrollbarY, modulesScrollbarW, modulesScrollbarH;
    float modulesScrollbarHandleY, modulesScrollbarHandleH;
    boolean modulesScrollbarDragging;
    float modulesScrollbarDragOffset;

    float settingsScroll;
    float settingsSmoothScroll;
    float maxSettingsScroll;
    float settingsScrollbarX, settingsScrollbarY, settingsScrollbarW, settingsScrollbarH;
    float settingsScrollbarHandleY, settingsScrollbarHandleH;
    boolean settingsScrollbarDragging;
    float settingsScrollbarDragOffset;
    final List<PreviewHit> previewHits = new ArrayList<>();
    final Map<String, Long> previewMarqueeStarted = new HashMap<>();

    record PreviewHit(String actionId, float x, float y, float w, float h) {}

    float swap;
    float anim;

    ModuleSubcategoryDefinition selectedSubcategory;
    float subcategoryScroll;
    float subcategorySmoothScroll;
    float maxSubcategoryScroll;
    float subcategoryViewportX, subcategoryViewportY, subcategoryViewportW, subcategoryViewportH;
    float subcategoryIndicatorX;
    float subcategoryIndicatorW;
    float subcategoryIndicatorStartX;
    float subcategoryIndicatorStartW;
    float subcategoryIndicatorTargetX;
    float subcategoryIndicatorTargetW;
    float subcategoryIndicatorProgress = 1.0f;
    boolean subcategoryIndicatorReady;
    float subcategoryLeftHintAnim;
    float subcategoryRightHintAnim;
    float subcategoryContentAnim = 1.0f;
    int subcategoryDirection = 1;

    String selected;
    String selectedTitle;
    String bindingId;

    ModulesMenuPanel(ModulesMenuCategory category, int index) {
        this.category = category;
        this.rows = new ModulesMenuResolver.Rows(category);
        this.index = index;
        this.glass = ModulesMenuStyle.glass();
        this.selectedSubcategory = defaultSubcategory();
    }

    void reset() {
        selected = null;
        selectedTitle = null;
        selectedSettings.clear();
        settingsScroll = 0.0f;
        settingsSmoothScroll = 0.0f;
        modulesScroll = 0.0f;
        modulesSmoothScroll = 0.0f;
        subcategoryViewportX = subcategoryViewportY = subcategoryViewportW = subcategoryViewportH = 0.0f;
        swap = 0.0f;
        hits.clear();
        settingHits.clear();
        subcategoryHits.clear();
        subcategoryIndicatorReady = false;
        subcategoryIndicatorProgress = 1.0f;
        subcategoryLeftHintAnim = 0.0f;
        subcategoryRightHintAnim = 0.0f;
        subcategoryContentAnim = 1.0f;
        subcategoryDirection = 1;
        previewHits.clear();
        previewMarqueeStarted.clear();
    }

    void syncGlassMaterial() {
        UiLiquidGlassMaterial currentGlass = ModulesMenuStyle.glass();
        if (!currentGlass.equals(glass)) {
            glass = currentGlass;
        }
    }

    void update() {
        syncGlassMaterial();
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        float target = selected == null ? 0.0f : 1.0f;

        swap = ScalarInterpolation.stepByRateIeee(swap, target, dt, 7.2f);
        swap = ScalarInterpolation.snapWithinIeee(swap, target, 0.0015f);

        subcategoryContentAnim = ScalarInterpolation.stepByRateIeee(subcategoryContentAnim, 1.0f, dt, 8.4f);
        subcategoryContentAnim = ScalarInterpolation.snapWithinIeee(subcategoryContentAnim, 1.0f, 0.0008f);

        subcategoryScroll = ScalarInterpolation.clampIeee(subcategoryScroll, 0.0f, maxSubcategoryScroll);
        subcategorySmoothScroll = ScalarInterpolation.stepByRateIeee(
                subcategorySmoothScroll, subcategoryScroll, dt, 14.0f);
        subcategorySmoothScroll = ScalarInterpolation.snapWithinIeee(subcategorySmoothScroll, subcategoryScroll, 0.02f);
    }

    ModuleSubcategoryDefinition activeSubcategory() {
        List<ModuleSubcategoryDefinition> available = category.subcategories();
        if (available.isEmpty()) {
            selectedSubcategory = null;
            return null;
        }
        if (selectedSubcategory != null) {
            for (ModuleSubcategoryDefinition candidate : available) {
                if (candidate.key().equals(selectedSubcategory.key())) {
                    selectedSubcategory = candidate;
                    return candidate;
                }
            }
        }
        selectedSubcategory = available.get(0);
        return selectedSubcategory;
    }

    void animateSubcategoryIndicator(float targetX, float targetW) {
        if (!Float.isFinite(targetX) || !Float.isFinite(targetW) || targetW <= 0.0f) return;
        if (!subcategoryIndicatorReady) {
            subcategoryIndicatorX = targetX;
            subcategoryIndicatorW = targetW;
            subcategoryIndicatorStartX = targetX;
            subcategoryIndicatorStartW = targetW;
            subcategoryIndicatorTargetX = targetX;
            subcategoryIndicatorTargetW = targetW;
            subcategoryIndicatorProgress = 1.0f;
            subcategoryIndicatorReady = true;
            return;
        }

        boolean targetChanged = Math.abs(targetX - subcategoryIndicatorTargetX) > 0.05f
                || Math.abs(targetW - subcategoryIndicatorTargetW) > 0.05f;
        if (targetChanged) {
            subcategoryIndicatorStartX = subcategoryIndicatorX;
            subcategoryIndicatorStartW = subcategoryIndicatorW;
            subcategoryIndicatorTargetX = targetX;
            subcategoryIndicatorTargetW = targetW;
            subcategoryIndicatorProgress = 0.0f;
        }

        if (subcategoryIndicatorProgress < 1.0f) {
            float dt = FastFps.frameTiming().frameDeltaSeconds();
            subcategoryIndicatorProgress = Math.min(1.0f, subcategoryIndicatorProgress + dt / 0.15f);
            float eased = Easing.OUT_CUBIC.applyClampedIeee(subcategoryIndicatorProgress);
            subcategoryIndicatorX = ScalarInterpolation.lerpClampedNativePrecision(subcategoryIndicatorStartX, subcategoryIndicatorTargetX, eased);
            subcategoryIndicatorW = ScalarInterpolation.lerpClampedNativePrecision(subcategoryIndicatorStartW, subcategoryIndicatorTargetW, eased);
        } else {
            subcategoryIndicatorX = subcategoryIndicatorTargetX;
            subcategoryIndicatorW = subcategoryIndicatorTargetW;
        }
    }

    void animateSubcategoryScrollHints(float leftTarget, float rightTarget) {
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        subcategoryLeftHintAnim = ScalarInterpolation.stepByRateIeee(
                subcategoryLeftHintAnim, ScalarInterpolation.clampUnitIeee(leftTarget), dt, 12.5f);
        subcategoryRightHintAnim = ScalarInterpolation.stepByRateIeee(
                subcategoryRightHintAnim, ScalarInterpolation.clampUnitIeee(rightTarget), dt, 12.5f);
        subcategoryLeftHintAnim = ScalarInterpolation.snapWithinIeee(
                subcategoryLeftHintAnim, ScalarInterpolation.clampUnitIeee(leftTarget), 0.002f);
        subcategoryRightHintAnim = ScalarInterpolation.snapWithinIeee(
                subcategoryRightHintAnim, ScalarInterpolation.clampUnitIeee(rightTarget), 0.002f);
    }

    float subcategoryHoverAnim(ModuleSubcategoryDefinition subcategory, boolean hover) {
        if (subcategory == null) return 0.0f;
        String key = subcategory.key();
        Float prev = subcategoryHoverAnim.get(key);
        float target = hover ? 1.0f : 0.0f;
        float current = prev == null ? 0.0f : prev;
        if (current == target) return target;
        float dt = ScalarInterpolation.clampIeee(FastFps.frameTiming().frameDeltaSeconds(), 0.0f, 0.1f);
        float next = ScalarInterpolation.stepByRateIeee(current, target, dt, 13.4f);
        next = ScalarInterpolation.snapWithinIeee(next, target, 0.002f);
        subcategoryHoverAnim.put(key, next);
        return next;
    }

    private ModuleSubcategoryDefinition defaultSubcategory() {
        List<ModuleSubcategoryDefinition> subcategories = category.subcategories();
        return subcategories.isEmpty() ? null : subcategories.get(0);
    }

    private void selectSubcategory(ModuleSubcategoryDefinition subcategory) {
        if (subcategory == null || subcategory.category() != category.moduleCategory()) return;
        List<ModuleSubcategoryDefinition> available = category.subcategories();
        int nextIndex = -1;
        for (int i = 0; i < available.size(); i++) {
            if (available.get(i).key().equals(subcategory.key())) {
                nextIndex = i;
                subcategory = available.get(i);
                break;
            }
        }
        if (nextIndex < 0) return;

        ModuleSubcategoryDefinition previous = activeSubcategory();
        if (previous != null && previous.key().equals(subcategory.key())) return;

        int previousIndex = previous == null ? 0 : available.indexOf(previous);
        subcategoryDirection = nextIndex >= previousIndex ? 1 : -1;
        selectedSubcategory = subcategory;
        subcategoryContentAnim = 0.08f;
        modulesScroll = 0.0f;
        modulesSmoothScroll = 0.0f;
        maxModulesScroll = 0.0f;
        modulesScrollbarX = modulesScrollbarY = modulesScrollbarW = modulesScrollbarH = 0.0f;
    }

    float enabledAnim(String id, boolean enabled) {
        Float prev = enabledAnim.get(id);
        float target = enabled ? 1.0f : 0.0f;
        if (prev != null && prev == target) return target;
        // A fixed per-frame lerp makes the checkmark fade finish too quickly at high FPS.
        // Match the previous 60-FPS curve while keeping the duration time-based.
        float dt = ScalarInterpolation.clampIeee(FastFps.frameTiming().frameDeltaSeconds(), 0.0f, 0.1f);
        float step = 1.0f - (float) Math.exp(-12.0f * dt);
        float next = ScalarInterpolation.lerpClampedNativePrecision(prev == null ? target : prev, target, step);
        next = ScalarInterpolation.snapWithinIeee(next, target, 0.0005f);
        enabledAnim.put(id, next);
        return next;
    }

    float hoverAnim(String id, boolean hover) {
        Float prev = hoverAnim.get(id);
        if (prev == null && !hover) return 0.0f;
        float target = hover ? 1.0f : 0.0f;
        float current = prev == null ? 0.0f : prev;
        if (current == target) return target;
        float dt = ScalarInterpolation.clampIeee(FastFps.frameTiming().frameDeltaSeconds(), 0.0f, 0.1f);
        float next = ScalarInterpolation.stepByRateIeee(current, target, dt, 11.9f);
        if (!hover && next < 0.001f) {
            hoverAnim.remove(id);
            return 0.0f;
        }
        next = ScalarInterpolation.snapWithinIeee(next, target, 0.002f);
        hoverAnim.put(id, next);
        return next;
    }

    float hoverAnimValue(String id) {
        Float value = hoverAnim.get(id);
        return value != null ? value : 0.0f;
    }

    boolean mousePressed(float mx, float my, int button) {
        if (selected != null && swap > 0.2f) {
            float backY = y + 28.0f * ModulesMenuScreen.computePortScale();
            float backH = 20.0f * ModulesMenuScreen.computePortScale();

            if ((button == combatant.client.input.InputKeys.MOUSE_RIGHT
                    || button == combatant.client.input.InputKeys.MOUSE_LEFT)
                    && ModulesMenuScreen.inside(mx, my, x, backY, w, backH)) {
                closeSettings();
                return true;
            }

            if (button == combatant.client.input.InputKeys.MOUSE_LEFT) {
                for (PreviewHit hit : previewHits) {
                    if (ModulesMenuScreen.inside(mx, my, hit.x(), hit.y(), hit.w(), hit.h()))
                        return ModulesMenuResolver.openPreview(selected, hit.actionId());
                }
            }

            try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MODULES, ModulesMenuScreen.computePortScale())) {
                SettingHit target = null;
                for (SettingHit hit : settingHits) {
                    if (hit.h > 0.0f && ModulesMenuScreen.inside(mx, my, hit.x, hit.y, hit.w, hit.h)) {
                        target = hit;
                        break;
                    }
                }
                for (Setting setting : selectedSettings) {
                    if (target != null && target.setting == setting) continue;
                    setting.mouseClickedOutsideSafely(mx, my, button);
                }
                if (target != null) {
                    target.setting.mouseClickedSafely(mx, my, button, target.x, target.y, target.w);
                    return true;
                }
            }

            if (button == combatant.client.input.InputKeys.MOUSE_LEFT && settingsScrollbarHit(mx, my)) {
                settingsScrollbarDragging = true;
                settingsScrollbarDragOffset = my - settingsScrollbarHandleY;
                updateSettingsScrollbarDrag(my);
                return true;
            }

            return true;
        }

        if (button == combatant.client.input.InputKeys.MOUSE_LEFT
                && ModulesMenuScreen.inside(mx, my, subcategoryViewportX, subcategoryViewportY,
                subcategoryViewportW, subcategoryViewportH)) {
            for (SubcategoryHit hit : subcategoryHits) {
                if (!ModulesMenuScreen.inside(mx, my, hit.x, hit.y, hit.w, hit.h)) continue;
                selectSubcategory(hit.subcategory);
                return true;
            }
        }

        if (button == combatant.client.input.InputKeys.MOUSE_LEFT && modulesScrollbarHit(mx, my)) {
            modulesScrollbarDragging = true;
            modulesScrollbarDragOffset = my - modulesScrollbarHandleY;
            updateModulesScrollbarDrag(my);
            return true;
        }

        for (ModuleHit hit : hits) {
            if (!ModulesMenuScreen.inside(mx, my, hit.x, hit.y, hit.w, hit.h)) continue;

            if (ModulesMenuScreen.isModuleListEditHeld()
                    && hit.toggleable
                    && (button == combatant.client.input.InputKeys.MOUSE_LEFT || button == combatant.client.input.InputKeys.MOUSE_RIGHT)) {
                ModulesMenuResolver.toggleModuleListVisibility(hit.id);
                return true;
            }

            if (button == combatant.client.input.InputKeys.MOUSE_LEFT && hit.toggleable) {
                ModulesMenuResolver.toggleEntry(hit.id);
                return true;
            }

            if (button == combatant.client.input.InputKeys.MOUSE_MIDDLE) {
                bindingId = hit.id;
                ModulesMenuResolver.beginBind(hit.id);
                return true;
            }

            if (button == combatant.client.input.InputKeys.MOUSE_RIGHT) {
                openSettings(hit.id);
                return true;
            }

            return true;
        }

        return true;
    }

    void mouseReleased(float mx, float my, int button) {
        if (button == combatant.client.input.InputKeys.MOUSE_LEFT) {
            modulesScrollbarDragging = false;
            settingsScrollbarDragging = false;
        }
        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MODULES, ModulesMenuScreen.computePortScale())) {
            for (Setting setting : selectedSettings) {
                setting.mouseReleasedSafely(mx, my, button);
            }
        }
    }

    void scroll(float mx, float my, double amount) {
        float delta = (float) (-amount * 20.0f * ModulesMenuScreen.computePortScale());

        if (selected == null && maxSubcategoryScroll > 0.5f
                && ModulesMenuScreen.inside(mx, my, subcategoryViewportX, subcategoryViewportY,
                subcategoryViewportW, subcategoryViewportH)) {
            subcategoryScroll = ScalarInterpolation.clampIeee(
                    subcategoryScroll + delta, 0.0f, maxSubcategoryScroll);
            return;
        }

        if (selected != null) {
            try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MODULES, ModulesMenuScreen.computePortScale())) {
                for (SettingHit hit : settingHits) {
                    if (!ModulesMenuScreen.inside(mx, my, hit.x, hit.y, hit.w, hit.h)) continue;
                    if (hit.setting.mouseScrolledSafely(mx, my, amount)) return;
                    break;
                }
            }
            settingsScroll = ScalarInterpolation.clampIeee(settingsScroll + delta, 0.0f, maxSettingsScroll);
        } else {
            modulesScroll = ScalarInterpolation.clampIeee(modulesScroll + delta, 0.0f, maxModulesScroll);
        }
    }

    boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (selected == null) {
            if (keyCode == combatant.client.input.InputKeys.UP) {
                modulesScroll = ScalarInterpolation.clampIeee(modulesScroll - 20.0f * ModulesMenuScreen.computePortScale(), 0.0f, maxModulesScroll);
                return true;
            }

            if (keyCode == combatant.client.input.InputKeys.DOWN) {
                modulesScroll = ScalarInterpolation.clampIeee(modulesScroll + 20.0f * ModulesMenuScreen.computePortScale(), 0.0f, maxModulesScroll);
                return true;
            }

            if (bindingId != null && !ClickGuiRenderer.waitingForKey) {
                bindingId = null;
            }

            return false;
        }

        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MODULES, ModulesMenuScreen.computePortScale())) {
            for (Setting setting : selectedSettings) {
                if (setting.keyPressedSafely(keyCode, scanCode, modifiers)) return true;
            }
        }

        if (keyCode == combatant.client.input.InputKeys.ESCAPE
                || keyCode == combatant.client.input.InputKeys.LEFT) {
            closeSettings();
            return true;
        }

        if (keyCode == combatant.client.input.InputKeys.UP) {
            settingsScroll = ScalarInterpolation.clampIeee(settingsScroll - 20.0f * ModulesMenuScreen.computePortScale(), 0.0f, maxSettingsScroll);
            return true;
        }

        if (keyCode == combatant.client.input.InputKeys.DOWN) {
            settingsScroll = ScalarInterpolation.clampIeee(settingsScroll + 20.0f * ModulesMenuScreen.computePortScale(), 0.0f, maxSettingsScroll);
            return true;
        }

        return false;
    }

    boolean charTyped(char chr, int modifiers) {
        if (selected == null) return false;
        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MODULES, ModulesMenuScreen.computePortScale())) {
            for (Setting setting : selectedSettings) {
                if (setting.charTypedSafely(chr, modifiers)) return true;
            }
        }
        return false;
    }

    void updateScrollbarDrag(float mx, float my) {
        if (modulesScrollbarDragging) updateModulesScrollbarDrag(my);
        if (settingsScrollbarDragging) updateSettingsScrollbarDrag(my);
    }

    boolean isDraggingScrollbar() {
        return modulesScrollbarDragging || settingsScrollbarDragging;
    }

    private boolean modulesScrollbarHit(float mx, float my) {
        return maxModulesScroll > 0.5f && ModulesMenuScreen.inside(mx, my, modulesScrollbarX - 3f * ModulesMenuScreen.computePortScale(), modulesScrollbarY, modulesScrollbarW + 6f * ModulesMenuScreen.computePortScale(), modulesScrollbarH);
    }

    private boolean settingsScrollbarHit(float mx, float my) {
        return maxSettingsScroll > 0.5f && ModulesMenuScreen.inside(mx, my, settingsScrollbarX - 3f * ModulesMenuScreen.computePortScale(), settingsScrollbarY, settingsScrollbarW + 6f * ModulesMenuScreen.computePortScale(), settingsScrollbarH);
    }

    private void updateModulesScrollbarDrag(float my) {
        float track = Math.max(1f, modulesScrollbarH - modulesScrollbarHandleH);
        float handleY = ScalarInterpolation.clampIeee(my - modulesScrollbarDragOffset, modulesScrollbarY, modulesScrollbarY + track);
        float t = (handleY - modulesScrollbarY) / track;
        modulesScroll = ScalarInterpolation.clampIeee(t * maxModulesScroll, 0.0f, maxModulesScroll);
    }

    private void updateSettingsScrollbarDrag(float my) {
        float track = Math.max(1f, settingsScrollbarH - settingsScrollbarHandleH);
        float handleY = ScalarInterpolation.clampIeee(my - settingsScrollbarDragOffset, settingsScrollbarY, settingsScrollbarY + track);
        float t = (handleY - settingsScrollbarY) / track;
        settingsScroll = ScalarInterpolation.clampIeee(t * maxSettingsScroll, 0.0f, maxSettingsScroll);
    }

    boolean hasOpenSettings() {
        return selected != null;
    }

    boolean openSettings(String id) {
        ModulesMenuResolver.ResolvedSettings resolved = ModulesMenuResolver.resolveSettings(id);
        if (resolved == null) return false;
        selected = resolved.getId();
        previewMarqueeStarted.clear();
        selectedTitle = resolved.title();
        selectedSettings.clear();
        selectedSettings.addAll(resolved.settings());
        settingsScroll = 0.0f;
        settingsSmoothScroll = 0.0f;
        return true;
    }

    void ensureRowVisible(int rowIndex, float rowH, float clipH) {
        if (rowIndex < 0 || rowH <= 0.0f || clipH <= 0.0f) return;
        float top = rowIndex * rowH;
        float bottom = top + rowH;
        if (top < modulesScroll) {
            modulesScroll = ScalarInterpolation.clampIeee(top, 0.0f, maxModulesScroll);
        } else if (bottom > modulesScroll + clipH) {
            modulesScroll = ScalarInterpolation.clampIeee(bottom - clipH, 0.0f, maxModulesScroll);
        }
    }

    void closeSettings() {
        selected = null;
        previewMarqueeStarted.clear();
        selectedSettings.clear();
        settingsScroll = 0.0f;
        settingsSmoothScroll = 0.0f;
    }

    record SubcategoryHit(ModuleSubcategoryDefinition subcategory, float x, float y, float w, float h) {
    }

    record ModuleHit(String id, float x, float y, float w, float h, boolean toggleable) {
        static ModuleHit clipped(String id, float x, float y, float w, float h, float top, float bottom,
                                 boolean toggleable) {
            float start = Math.max(top, y);
            float end = Math.min(bottom, y + h);
            return end > start ? new ModuleHit(id, x, start, w, end - start, toggleable) : null;
        }
    }

    record SettingHit(Setting setting, float x, float y, float w, float h) {
        static SettingHit clipped(Setting setting, float x, float y, float w, float h, float top, float bottom) {
            float start = Math.max(top, y);
            float end = Math.min(bottom, y + h);
            return end > start ? new SettingHit(setting, x, start, w, end - start) : null;
        }
    }
}
