/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.main;

import combatant.client.config.ConfigLang;
import combatant.client.config.ConfigPaths;
import combatant.client.config.SettingDef;
import combatant.client.config.SettingOwner;
import combatant.client.config.model.Reason;
import combatant.client.config.profile.ConfigProfileDiff;
import combatant.client.config.profile.ConfigProfileMeta;
import combatant.client.config.profile.ConfigProfileService;
import combatant.client.config.profile.ConfigProfileType;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.Selection;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.ClickGuiSearch;
import combatant.client.features.gui.clickgui.layout.screen.settings.SettingsGuiPalette;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.config.ConfigDiffPanelComponent;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.config.ConfigProfileQuickActions;
import combatant.client.features.gui.clickgui.layout.screen.settings.subsystem.MainSettingsContributor;
import combatant.client.features.gui.clickgui.layout.screen.settings.subsystem.MainSettingsRegistry;
import combatant.client.features.gui.clickgui.settings.Setting;
import combatant.client.features.gui.clickgui.settings.SettingErrorView;
import combatant.client.features.gui.clickgui.settings.SettingFactory;
import combatant.client.features.gui.clickgui.settings.SettingIsolation;
import combatant.client.features.gui.clickgui.settings.SettingOverlayHost;
import combatant.client.features.gui.clickgui.settings.SettingRenderContext;
import combatant.client.features.gui.clickgui.settings.SettingRenderSurface;
import combatant.client.features.gui.clickgui.sound.GuiSound;
import combatant.client.features.gui.clickgui.util.ClickGuiI18n;
import combatant.client.features.gui.clickgui.util.ClickGuiMath;
import combatant.client.features.theme.Theme;
import combatant.client.input.InputKeys;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.helpers.ScissorFunction;
import combatant.client.render.helpers.SystemCursor;
import combatant.client.util.logging.DebugLog;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Main Settings tab: grouped navigation with pins, search, dependency-aware rows with reset
 * actions, compact profile tools/presets and diff drawer.
 */
public final class MainSettingsComponent {
    private static final float NAV_WIDTH = 212f;
    private static final float CONTENT_PAD = 18f;
    private static final float HEADER_H = 58f;
    private static final float RESET_GUTTER = 26f;
    private static final float SETTING_GAP = 14f;
    private static final float GROUP_HEADER_H = 24f;
    private static final float GROUP_HEADER_GAP = 6f;
    private static final float SEARCH_ROW_H = 46f;
    private static final float SEARCH_ROW_GAP = 8f;
    private static final float NAV_HEADER_H = 24f;
    private static final float NAV_ROW_H = 42f;
    private static final float NAV_ROW_GAP = 6f;
    private static final float ACTION_BTN = 28f;
    private static final float ACTION_GAP = 6f;
    private static final long STATUS_DURATION_MS = 2800L;
    private static final long RESET_ARM_WINDOW_MS = 3000L;
    private static final long HIGHLIGHT_DURATION_MS = 1800L;
    private static final int WARN_COLOR = 0xFFFF9C8A;

    private enum Popover { NONE, TOOLS, PRESETS }

    private final MainSettingsRegistry registry = MainSettingsRegistry.get();
    private final Map<String, Section> sectionsById = new LinkedHashMap<>();
    private final List<RowEntry> rows = new ArrayList<>();
    private final List<SettingHit> settingHits = new ArrayList<>();
    private final List<CategoryHit> categoryHits = new ArrayList<>();
    private final List<SearchHit> searchHits = new ArrayList<>();
    private final List<ActionHit> actionHits = new ArrayList<>();
    private final List<PopoverHit> popoverHits = new ArrayList<>();
    private final Map<String, Float> categoryHoverAnim = new LinkedHashMap<>();
    private final Map<String, Float> hoverAnims = new LinkedHashMap<>();
    private String selectedId = "";
    private long registryRevision = -1L;

    private float scroll;
    private float smoothedScroll;
    private boolean draggingScrollbar;
    private boolean scrollbarVisible;
    private float scrollbarX;
    private float scrollbarY;
    private float scrollbarW;
    private float scrollbarH;
    private float scrollbarThumbY;
    private float scrollbarThumbH;
    private float scrollbarMaxScroll;
    private float scrollbarDragOffset;
    private float rightX;
    private float rightY;
    private float rightW;
    private float rightH;
    private float contentX;
    private float contentY;
    private float contentW;
    private float contentH;

    private float navX;
    private float navY;
    private float navW;
    private float navH;
    private float navScroll;

    private final SettingsUiState uiState = new SettingsUiState();
    private SettingsUiStateStore uiStateStore;
    private boolean uiStateLoaded;

    private String lastSearchQuery;
    private long lastSearchVersion = -1L;
    private List<SettingsSearch.Match> searchMatches = List.of();
    private int searchSelected;

    private Setting hoveredSetting;
    private String hoveredSettingSectionId;
    private Setting hoveredResetSetting;
    private SettingsSearch.Match hoveredSearchMatch;
    private String hoveredActionHint;
    private Setting highlightedResetTarget;
    private String statusMessage;
    private long statusUntilMs;
    private String pendingFocusSetting;
    private String highlightedSettingId;
    private long highlightSettingUntilMs;

    private Popover openPopover = Popover.NONE;
    private Rect presetsButton = Rect.ZERO;
    private Rect toolsButton = Rect.ZERO;
    private Rect resetButton = Rect.ZERO;
    private float popoverX;
    private float popoverY;
    private float popoverW;
    private float popoverH;

    private String armedSectionResetId;
    private long armedSectionResetUntilMs;

    private final ConfigDiffPanelComponent diffPanel = new ConfigDiffPanelComponent();
    private ConfigProfileMeta diffProfile;
    private ConfigProfileDiff diffResult;
    private String diffError;

    private final SettingOverlayHost overlayHost = new SettingOverlayHost();

    public MainSettingsComponent() {
        rebuildSettings();
    }

    private static List<Setting> buildSettings(List<SettingDef> defs, SettingOwner owner, List<Setting> additional) {
        List<Setting> out = new ArrayList<>(SettingFactory.fromDefs(owner, defs));
        if (additional != null) out.addAll(additional);
        for (Setting setting : out) {
            setting.setParent(owner);
            setting.preflightI18n();
        }
        return out;
    }

    public void resetScroll() {
        scroll = 0f;
        smoothedScroll = 0f;
        draggingScrollbar = false;
        navScroll = 0f;
        overlayHost.closeImmediately();
        openPopover = Popover.NONE;
        closeDiff();
        armedSectionResetId = null;
        armedSectionResetUntilMs = 0L;
        pendingFocusSetting = null;
        popoverHits.clear();
    }

    private void ensureUiStateLoaded() {
        if (uiStateLoaded) return;
        uiStateLoaded = true;
        try {
            Path file = ConfigPaths.root().resolve("main_settings_ui.json");
            uiStateStore = new SettingsUiStateStore(file);
            SettingsUiState loaded = uiStateStore.load();
            uiState.replacePinned(loaded.pinnedSectionIds());
        } catch (RuntimeException failure) {
            uiStateStore = null;
            DebugLog.warn("[Combatant][MainSettings] Failed to load UI state: %s", failure.getMessage());
        }
    }

    private void saveUiState() {
        if (uiStateStore == null) return;
        try {
            if (!uiStateStore.save(uiState)) {
                DebugLog.warn("[Combatant][MainSettings] Failed to save UI state to %s", uiStateStore.file());
            }
        } catch (RuntimeException failure) {
            DebugLog.warn("[Combatant][MainSettings] Failed to save UI state: %s", failure.getMessage());
        }
    }

    public void render(float menuX, float menuY, float menuW, float menuH, float mx, float my) {
        ensureSettings();
        ensureUiStateLoaded();
        SettingsGuiPalette palette = SettingsGuiPalette.current();

        float areaX = menuX + 62f;
        float areaY = menuY + 66f;
        float areaW = menuW - 84f;
        float areaH = menuH - 78f;
        float leftW = NAV_WIDTH;

        float leftX = areaX;
        float leftY = areaY;
        float leftH = areaH;
        rightX = leftX + leftW;
        rightY = areaY;
        rightW = Math.max(1f, areaW - leftW);
        rightH = areaH;
        navX = leftX;
        navY = leftY;
        navW = leftW;
        navH = leftH;

        int accent = Theme.theme().accent();
        int navA = SettingsGuiPalette.withAlpha(SettingsGuiPalette.mix(palette.workspaceWashLeft(), accent, 0.035f), 74);
        int navB = SettingsGuiPalette.withAlpha(SettingsGuiPalette.mix(palette.navigationPlaneBottom(), accent, 0.020f), 92);
        int detailA = SettingsGuiPalette.withAlpha(SettingsGuiPalette.mix(palette.workspaceWashRight(), accent, 0.018f), 38);
        int detailB = SettingsGuiPalette.withAlpha(SettingsGuiPalette.mix(palette.contentPlaneBottom(), accent, 0.022f), 54);
        LayoutRender2D.rectQuad(leftX, leftY, leftW, leftH, navA,
                SettingsGuiPalette.withAlpha(navA, 54), SettingsGuiPalette.withAlpha(navB, 68), navB);
        LayoutRender2D.rectQuad(rightX, rightY, rightW, rightH, detailA,
                SettingsGuiPalette.withAlpha(detailA, 30), SettingsGuiPalette.withAlpha(detailB, 40), detailB);

        float dividerW = Math.max(0.65f, 1.2f);
        LayoutRender2D.rectQuad(rightX, areaY + 14f, dividerW, Math.max(1f, areaH - 28f),
                LayoutRender2D.alpha(palette.menuLineStrong(), 0.18f),
                LayoutRender2D.alpha(palette.menuLineStrong(), 0.32f),
                LayoutRender2D.alpha(palette.menuLineStrong(), 0.32f),
                LayoutRender2D.alpha(palette.menuLineStrong(), 0.18f));

        renderCategoryList(leftX, leftY, leftW, mx, my, palette);
        renderSettingsPanel(mx, my, palette);
    }

    public boolean mousePressedScrollbar(float mx, float my, int button) {
        if (diffPanel.isActive()) return diffPanel.mousePressedScrollbar(mx, my, button);
        if (overlayHost.hasActiveOverlay() || openPopover != Popover.NONE) return false;
        if (button != InputKeys.MOUSE_LEFT || !isScrollbarHovered(mx, my)) return false;
        draggingScrollbar = true;
        scrollbarDragOffset = ClickGuiMath.insideRect(mx, my, scrollbarX, scrollbarThumbY, scrollbarW, scrollbarThumbH)
                ? my - scrollbarThumbY
                : scrollbarThumbH * 0.5f;
        scrollToMouse(my);
        return true;
    }

    public boolean mouseClicked(float mx, float my, int button) {
        if (button != InputKeys.MOUSE_LEFT && button != InputKeys.MOUSE_RIGHT) return false;
        ensureSettings();
        ensureUiStateLoaded();

        if (diffPanel.isActive()) {
            if (button == InputKeys.MOUSE_LEFT) {
                ConfigDiffPanelComponent.HeaderAction action = diffPanel.headerAction(mx, my, button);
                if (action == ConfigDiffPanelComponent.HeaderAction.CLOSE) {
                    closeDiff();
                    return true;
                }
                if (action == ConfigDiffPanelComponent.HeaderAction.SAVE) {
                    overwriteDiffProfile();
                    return true;
                }
                if (action == ConfigDiffPanelComponent.HeaderAction.CONSUMED) return true;
                diffPanel.close();
            } else if (ClickGuiMath.insideRect(mx, my, rightX, rightY, rightW, rightH)) {
                return true;
            }
        }

        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MAIN_SETTINGS, overlayHost)) {
            if (overlayHost.hasActiveOverlay()) {
                if (overlayHost.mouseClicked(mx, my, button)) return true;
            }
            if (openPopover != Popover.NONE) {
                if (ClickGuiMath.insideRect(mx, my, popoverX, popoverY, popoverW, popoverH)) {
                    if (button == InputKeys.MOUSE_LEFT) {
                        for (PopoverHit hit : popoverHits) {
                            if (ClickGuiMath.insideRect(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) {
                                triggerPopoverHit(hit.id());
                                return true;
                            }
                        }
                    }
                    return true;
                }
                openPopover = Popover.NONE;
                return true;
            }
            if (isScrollbarHovered(mx, my)) return true;

            for (ActionHit hit : actionHits) {
                if (!ClickGuiMath.insideRect(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) continue;
                if (button == InputKeys.MOUSE_LEFT) handleHeaderAction(hit.key());
                return true;
            }

            for (CategoryHit hit : categoryHits) {
                if (!ClickGuiMath.insideRect(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) continue;
                if (button == InputKeys.MOUSE_LEFT && hit.hasPin()
                        && ClickGuiMath.insideRect(mx, my, hit.pinX(), hit.pinY(), hit.pinW(), hit.pinH())) {
                    togglePinSection(hit.sectionId());
                    return true;
                }
                if (button == InputKeys.MOUSE_LEFT && hit.hasReorder()
                        && ClickGuiMath.insideRect(mx, my, hit.upX(), hit.upY(), hit.upW(), hit.upH())) {
                    movePinnedSection(hit.sectionId(), -1);
                    return true;
                }
                if (button == InputKeys.MOUSE_LEFT && hit.hasReorder()
                        && ClickGuiMath.insideRect(mx, my, hit.downX(), hit.downY(), hit.downW(), hit.downH())) {
                    movePinnedSection(hit.sectionId(), 1);
                    return true;
                }
                if (button == InputKeys.MOUSE_RIGHT) {
                    togglePinSection(hit.sectionId());
                    return true;
                }
                if (clickedSearchActive()) clearSearch();
                if (!hit.sectionId().equals(selectedId)) {
                    selectedId = hit.sectionId();
                    resetScroll();
                    GuiSound.CHANGE_MODE.feedback(0.70);
                }
                return true;
            }

            if (!ClickGuiMath.insideRect(mx, my, rightX, rightY, rightW, rightH)) return false;

            if (clickedSearchActive()) {
                if (button == InputKeys.MOUSE_LEFT) {
                    for (SearchHit hit : searchHits) {
                        if (!ClickGuiMath.insideRect(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) continue;
                        if (hit.index() >= 0 && hit.index() < searchMatches.size()) {
                            searchSelected = hit.index();
                            jumpToMatch(searchMatches.get(hit.index()));
                        }
                        return true;
                    }
                }
                return true;
            }

            if (ClickGuiMath.insideRect(mx, my, contentX, contentY, contentW, contentH)) {
                SettingHit clicked = null;
                for (SettingHit hit : settingHits) {
                    if (ClickGuiMath.insideRect(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) {
                        clicked = hit;
                        break;
                    }
                }
                if (clicked != null) {
                    boolean gutter = mx >= clicked.x() + clicked.w() - RESET_GUTTER + 1f;
                    ConfigValue<?> value = clicked.setting().getConfigValue();
                    if (button == InputKeys.MOUSE_RIGHT) {
                        resetSetting(clicked.setting(), selectedSection());
                        return true;
                    }
                    if (button == InputKeys.MOUSE_LEFT && gutter) {
                        if (value != null && !SettingResetController.isDefault(value)) {
                            resetSetting(clicked.setting(), selectedSection());
                        }
                        return true;
                    }
                }
                if (button == InputKeys.MOUSE_LEFT) {
                    for (SettingHit hit : settingHits) {
                        if (hit == clicked) {
                            hit.setting().mouseClickedSafely(mx, my, button, hit.x(), hit.y(),
                                    Math.max(1f, hit.w() - RESET_GUTTER));
                        } else {
                            hit.setting().mouseClickedOutsideSafely(mx, my, button);
                        }
                    }
                    return clicked != null;
                }
                return true;
            }
        }
        return true;
    }

    public void mouseReleased(float mx, float my, int button) {
        if (diffPanel.isActive()) {
            diffPanel.mouseReleased(button);
            return;
        }
        if (button == InputKeys.MOUSE_LEFT) draggingScrollbar = false;
        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MAIN_SETTINGS, overlayHost)) {
            if (overlayHost.hasActiveOverlay()) {
                overlayHost.mouseReleased(mx, my, button);
                return;
            }
            Section section = selectedSection();
            List<Setting> settings = section == null ? null : section.settings();
            if (settings == null) return;
            for (Setting setting : settings) setting.mouseReleasedSafely(mx, my, button);
        }
    }

    public void scroll(float mx, float my, double amount) {
        if (diffPanel.isActive()) {
            if (ClickGuiMath.insideRect(mx, my, rightX, rightY, rightW, rightH)) {
                diffPanel.scroll(mx, my, amount);
            }
            return;
        }
        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MAIN_SETTINGS, overlayHost)) {
            if (overlayHost.hasActiveOverlay() && overlayHost.mouseScrolled(mx, my, amount)) return;
        }
        if (openPopover != Popover.NONE) return;
        if (ClickGuiMath.insideRect(mx, my, navX, navY, navW, navH)) {
            navScroll += (float) (amount * 24f);
            return;
        }
        if (!ClickGuiMath.insideRect(mx, my, rightX, rightY, rightW, rightH)) return;
        scroll += (float) (amount * 22f);
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        ensureSettings();
        if (diffPanel.isActive()) {
            if (diffPanel.keyPressed(keyCode, scanCode, modifiers)) return true;
            if (keyCode == InputKeys.ESCAPE) {
                closeDiff();
                return true;
            }
            return true;
        }
        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MAIN_SETTINGS, overlayHost)) {
            if (overlayHost.hasActiveOverlay() && overlayHost.keyPressed(keyCode, scanCode, modifiers)) return true;
        }
        if (openPopover != Popover.NONE) {
            if (keyCode == InputKeys.ESCAPE) openPopover = Popover.NONE;
            return true;
        }
        if (clickedSearchActive()) {
            if (keyCode == InputKeys.ESCAPE) {
                clearSearch();
                return true;
            }
            if (keyCode == InputKeys.UP || keyCode == InputKeys.DOWN) {
                int size = searchMatches.size();
                if (size > 0) {
                    int delta = keyCode == InputKeys.UP ? -1 : 1;
                    searchSelected = Math.floorMod(searchSelected + delta, size);
                }
                return true;
            }
            if (keyCode == InputKeys.PAGE_UP || keyCode == InputKeys.PAGE_DOWN) {
                int size = searchMatches.size();
                if (size > 0) {
                    int delta = keyCode == InputKeys.PAGE_UP ? -5 : 5;
                    searchSelected = Math.max(0, Math.min(size - 1, searchSelected + delta));
                }
                return true;
            }
            if (keyCode == InputKeys.ENTER || keyCode == InputKeys.KP_ENTER) {
                if (!searchMatches.isEmpty()) {
                    jumpToMatch(searchMatches.get(Math.max(0, Math.min(searchSelected, searchMatches.size() - 1))));
                }
                return true;
            }
            return false;
        }
        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MAIN_SETTINGS, overlayHost)) {
            Section section = selectedSection();
            if (section == null) return false;
            for (Setting setting : section.settings()) {
                if (setting.keyPressedSafely(keyCode, scanCode, modifiers)) return true;
            }
        }
        return false;
    }

    public boolean charTyped(char chr, int modifiers) {
        if (diffPanel.isActive()) {
            diffPanel.charTyped(chr);
            return true;
        }
        ensureSettings();
        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MAIN_SETTINGS, overlayHost)) {
            if (overlayHost.hasActiveOverlay()) {
                overlayHost.charTyped(chr, modifiers);
                return true;
            }
        }
        if (openPopover != Popover.NONE) return true;
        if (ClickGuiSearch.isActive() || clickedSearchActive()) return false;
        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MAIN_SETTINGS, overlayHost)) {
            Section section = selectedSection();
            if (section == null) return false;
            for (Setting setting : section.settings()) {
                if (setting.charTypedSafely(chr, modifiers)) return true;
            }
        }
        return false;
    }

    // Navigation

    private List<Section> orderedSections() {
        List<String> orderedIds = uiState.orderSections(new ArrayList<>(sectionsById.keySet()));
        List<Section> out = new ArrayList<>(orderedIds.size());
        for (String id : orderedIds) {
            Section section = sectionsById.get(id);
            if (section != null) out.add(section);
        }
        return out;
    }

    private void renderCategoryList(float x, float y, float w, float mx, float my, SettingsGuiPalette palette) {
        categoryHits.clear();
        List<Section> ordered = orderedSections();
        List<Section> pinned = new ArrayList<>();
        List<Section> unpinned = new ArrayList<>();
        for (Section section : ordered) {
            if (uiState.isPinned(section.id())) pinned.add(section);
            else unpinned.add(section);
        }
        List<NavEntry> entries = new ArrayList<>();
        if (!pinned.isEmpty()) {
            entries.add(new NavEntry(true, ClickGuiI18n.tr("clickgui.settings.main.nav.pinned", "Pinned"), pinned.size(), null));
            for (Section section : pinned) entries.add(new NavEntry(false, null, 0, section));
        }
        if (!unpinned.isEmpty()) {
            entries.add(new NavEntry(true, ClickGuiI18n.tr("clickgui.settings.main.nav.sections", "Sections"), unpinned.size(), null));
            for (Section section : unpinned) entries.add(new NavEntry(false, null, 0, section));
        }
        float viewportY = y + 6f;
        float viewportH = Math.max(1f, navH - 12f);
        float totalH = 0f;
        for (int i = 0; i < entries.size(); i++) {
            totalH += entries.get(i).isHeader() ? NAV_HEADER_H : NAV_ROW_H;
            if (i + 1 < entries.size()) totalH += NAV_ROW_GAP;
        }
        float maxNavScroll = Math.max(0f, totalH - viewportH);
        navScroll = clamp(navScroll, -maxNavScroll, 0f);
        boolean clipped = ScissorFunction.pushRaw(x, viewportY, w, viewportH);
        try {
            float rowY = viewportY + 6f + navScroll;
            float pad = 12f;
            float rowW = w - pad * 2f;
            TextRenderer medium = BuiltinFontCatalog.ONEST_MEDIUM.renderer();
            TextRenderer regular = BuiltinFontCatalog.ONEST_REGULAR.renderer();
            for (NavEntry entry : entries) {
                if (entry.isHeader()) {
                    float headerH = NAV_HEADER_H;
                    if (rowY + headerH >= viewportY - 4f && rowY <= viewportY + viewportH + 4f) {
                        String label = entry.label();
                        float size = 10.2f;
                        float ty = rowY + (headerH - LayoutRender2D.textHeight(medium, size)) * 0.5f - 1f;
                        float labelW = LayoutRender2D.textWidth(medium, label, size);
                        LayoutRender2D.drawText(medium, label, x + pad + 4f, ty, size,
                                SettingsGuiPalette.withAlpha(palette.panelMuted(), 205), false);
                        String count = "(" + entry.count() + ")";
                        float countW = LayoutRender2D.textWidth(regular, count, 9.2f);
                        LayoutRender2D.drawText(regular, count, x + pad + 4f + labelW + 6f, ty + 0.8f, 9.2f,
                                SettingsGuiPalette.withAlpha(palette.panelMuted(), 140), false);
                        float lineX = x + pad + 4f + labelW + 6f + countW + 10f;
                        float lineW = Math.max(0f, x + w - pad - 4f - lineX);
                        if (lineW > 4f) {
                            LayoutRender2D.rectQuad(lineX, rowY + headerH * 0.5f, lineW, 1f,
                                    SettingsGuiPalette.withAlpha(palette.menuLineLow(), 72),
                                    SettingsGuiPalette.withAlpha(palette.menuLineMid(), 110),
                                    SettingsGuiPalette.withAlpha(palette.menuLineMid(), 110),
                                    SettingsGuiPalette.withAlpha(palette.menuLineLow(), 72));
                        }
                    }
                    rowY += headerH + NAV_ROW_GAP;
                    continue;
                }
                Section section = entry.section();
                if (section == null) continue;
                String sectionId = section.id();
                float rowH = NAV_ROW_H;
                boolean visibleRow = rowY + rowH >= viewportY - 4f && rowY <= viewportY + viewportH + 4f;
                if (visibleRow) {
                    boolean active = sectionId.equals(selectedId);
                    boolean failed = sectionFailed(section);
                    boolean pinnedSection = uiState.isPinned(sectionId);
                    float rowX = x + pad;
                    boolean hover = ClickGuiMath.insideRect(mx, my, rowX, rowY, rowW, rowH);
                    float hoverAnim = ScalarInterpolation.lerpClampedNativePrecision(
                            categoryHoverAnim.getOrDefault(sectionId, 0f), hover ? 1f : 0f, 0.20f);
                    categoryHoverAnim.put(sectionId, hoverAnim);

                    if (active || hoverAnim > 0.01f) {
                        int left = active
                                ? SettingsGuiPalette.withAlpha(palette.menuCategorySelectedLeft(), 142)
                                : LayoutRender2D.alpha(palette.menuCategoryHoverLeft(), hoverAnim * 0.62f);
                        int accentCol = Theme.theme().accent();
                        int right = active
                                ? SettingsGuiPalette.withAlpha(SettingsGuiPalette.mix(palette.menuCategorySelectedRight(), accentCol, 0.045f), 154)
                                : LayoutRender2D.alpha(palette.menuCategoryHoverRight(), hoverAnim * 0.62f);
                        LayoutRender2D.roundedQuad(rowX, rowY, rowW, rowH, 11f, left, right, right, left);
                    }
                    if (active) {
                        boolean selectedClip = ClipFunction.pushRoundedRect(rowX, rowY, rowW, rowH, 11f);
                        try {
                            float stripW = Math.max(2f, 4.2f);
                            int accentCol = Theme.theme().accent();
                            int accentSoft = Theme.theme().accentSoft();
                            LayoutRender2D.rectQuad(rowX - 1f, rowY - 2f, stripW, rowH + 4f,
                                    SettingsGuiPalette.withAlpha(accentSoft, 170), SettingsGuiPalette.withAlpha(accentCol, 238),
                                    SettingsGuiPalette.withAlpha(accentCol, 238), SettingsGuiPalette.withAlpha(accentSoft, 170));
                        } finally {
                            if (selectedClip) ClipFunction.pop();
                        }
                    }

                    int textColor = failed
                            ? LayoutRender2D.alpha(0xFFFF7777, 0.82f + 0.18f * hoverAnim)
                            : active ? palette.menuHeaderText()
                            : LayoutRender2D.alpha(palette.panelMuted(), 0.72f + 0.20f * hoverAnim);
                    float iconSize = 17f;
                    float iconX = x + 24f;
                    float iconY = rowY + (rowH - iconSize) * 0.5f;
                    CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(
                            section.contributor().icon(), iconX, iconY, iconSize, iconSize,
                            SvgRenderOptions.overrideColor(textColor)));

                    float pinArea = 26f;
                    float reorderArea = pinnedSection && hoverAnim > 0.05f ? 16f : 0f;
                    float titleX = x + 50f;
                    float titleMaxW = Math.max(24f, rowX + rowW - pinArea - reorderArea - titleX - 4f);
                    String fittedTitle = LayoutRender2D.fitText(medium, section.title(), 13.4f, titleMaxW);
                    LayoutRender2D.drawText(medium, fittedTitle, titleX,
                            rowY + (rowH - LayoutRender2D.textHeight(medium, 13.4f)) * 0.5f - 1f,
                            13.4f, textColor, false);
                    if (failed) SettingErrorView.warning(x + w - 52f, rowY + 11f, 16f, 1f);

                    float pinSize = 22f;
                    float pinX = rowX + rowW - pinSize - 2f;
                    float pinY = rowY + (rowH - pinSize) * 0.5f;
                    boolean pinHover = hover && ClickGuiMath.insideRect(mx, my, pinX, pinY, pinSize, pinSize);
                    int accentCol = Theme.theme().accent();
                    float pinAlpha;
                    if (pinnedSection) pinAlpha = pinHover ? 1f : 0.88f;
                    else pinAlpha = pinHover ? 0.95f : hoverAnim * 0.55f;
                    if (pinAlpha > 0.02f) {
                        int pinColor = pinnedSection
                                ? SettingsGuiPalette.mix(palette.menuHeaderText(), accentCol, 0.35f + (pinHover ? 0.25f : 0f))
                                : LayoutRender2D.alpha(palette.panelMuted(), pinAlpha);
                        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of("map-pin",
                                pinX + 5f, pinY + 5f, 12f, 12f, SvgRenderOptions.overrideColor(pinColor)));
                        if (pinHover) SystemCursor.set(SystemCursor.CursorType.HAND);
                    }
                    float upX = 0f, upY = 0f, downX = 0f, downY = 0f;
                    boolean hasReorder = pinnedSection && hoverAnim > 0.35f;
                    if (hasReorder) {
                        upX = rowX + rowW - pinSize - 16f;
                        upY = rowY + 5f;
                        downX = upX;
                        downY = rowY + rowH - 17f;
                        boolean upHover = ClickGuiMath.insideRect(mx, my, upX, upY, 14f, 12f);
                        boolean downHover = ClickGuiMath.insideRect(mx, my, downX, downY, 14f, 12f);
                        int upColor = upHover ? palette.menuHeaderText() : SettingsGuiPalette.withAlpha(palette.panelMuted(), 190);
                        int downColor = downHover ? palette.menuHeaderText() : SettingsGuiPalette.withAlpha(palette.panelMuted(), 190);
                        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of("chevron-up",
                                upX + 1f, upY, 12f, 12f, SvgRenderOptions.overrideColor(upColor)));
                        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of("chevron-down",
                                downX + 1f, downY, 12f, 12f, SvgRenderOptions.overrideColor(downColor)));
                        if (upHover || downHover) SystemCursor.set(SystemCursor.CursorType.HAND);
                    }
                    categoryHits.add(new CategoryHit(sectionId, rowX, rowY, rowW, rowH,
                            pinX, pinY, pinSize, pinSize,
                            hasReorder, upX, upY, 14f, 12f, downX, downY, 14f, 12f));
                }
                rowY += rowH + NAV_ROW_GAP;
            }
        } finally {
            if (clipped) ScissorFunction.pop();
        }
        if (maxNavScroll > 0.5f) {
            float trackX = x + w - 5f;
            float trackY = viewportY + 2f;
            float trackH = viewportH - 4f;
            float thumbH = Math.max(22f, trackH * (viewportH / Math.max(viewportH, totalH)));
            float ratio = maxNavScroll <= 0f ? 0f : (-navScroll / maxNavScroll);
            float thumbY = trackY + (trackH - thumbH) * clamp(ratio, 0f, 1f);
            LayoutRender2D.roundedQuad(trackX, trackY, 3.5f, trackH, 1.75f,
                    palette.panelScrollTrackA(), palette.panelScrollTrackB(),
                    palette.panelScrollTrackB(), palette.panelScrollTrackA());
            LayoutRender2D.roundedQuad(trackX, thumbY, 3.5f, thumbH, 1.75f,
                    palette.panelScrollHandleA(), palette.panelScrollHandleB(),
                    palette.panelScrollHandleB(), palette.panelScrollHandleA());
        }
    }

    // Content panel

    private void renderSettingsPanel(float mx, float my, SettingsGuiPalette palette) {
        hoveredSetting = null;
        hoveredSettingSectionId = null;
        hoveredResetSetting = null;
        hoveredSearchMatch = null;
        hoveredActionHint = null;
        highlightedResetTarget = null;

        long now = System.currentTimeMillis();
        if (statusMessage != null && now >= statusUntilMs) statusMessage = null;
        if (highlightedSettingId != null && now >= highlightSettingUntilMs) highlightedSettingId = null;
        if (armedSectionResetId != null && now >= armedSectionResetUntilMs) {
            armedSectionResetId = null;
            armedSectionResetUntilMs = 0L;
        }

        String searchText = ClickGuiSearch.getText();
        boolean searchActive = searchText != null && !searchText.isBlank();
        refreshSearchIfNeeded(searchText);
        Section selected = selectedSection();
        if (armedSectionResetId != null && !armedSectionResetId.equals(selectedId)) {
            armedSectionResetId = null;
            armedSectionResetUntilMs = 0L;
        }

        float pad = CONTENT_PAD;
        contentX = rightX + pad;
        contentY = rightY + HEADER_H;
        float contentBottom = rightY + rightH - 14f;
        contentH = Math.max(40f, contentBottom - contentY);
        float fullContentW = Math.max(1f, rightW - pad * 2f);

        if (searchActive) {
            float totalH = searchMatches.isEmpty() ? 0f
                    : searchMatches.size() * SEARCH_ROW_H + (searchMatches.size() - 1) * SEARCH_ROW_GAP;
            boolean willScroll = totalH > contentH + 0.5f;
            contentW = Math.max(1f, fullContentW - (willScroll ? 14f : 0f));
            overlayHost.setViewport(contentX, contentY, contentW, contentH);
            renderSearchResults(mx, my, palette, totalH);
        } else {
            buildRows();
            float totalH = totalRowsHeight();
            float maxScroll = Math.max(0f, totalH - contentH);
            boolean willScroll = maxScroll > 0.5f;
            contentW = Math.max(1f, fullContentW - (willScroll ? 14f : 0f));
            overlayHost.setViewport(contentX, contentY, contentW, contentH);
            if (pendingFocusSetting != null) {
                float offset = 0f;
                boolean found = false;
                for (int i = 0; i < rows.size(); i++) {
                    RowEntry entry = rows.get(i);
                    if (entry instanceof SettingRow row && pendingFocusSetting.equals(row.setting().getName())) {
                        found = true;
                        break;
                    }
                    offset += entry.height();
                    if (i + 1 < rows.size()) offset += entry.gap();
                }
                if (found) {
                    scroll = clamp(-(offset - 4f), -maxScroll, 0f);
                    smoothedScroll = scroll;
                    highlightedSettingId = pendingFocusSetting;
                    highlightSettingUntilMs = System.currentTimeMillis() + HIGHLIGHT_DURATION_MS;
                }
                pendingFocusSetting = null;
            }
            updateScrollbarMetrics(maxScroll, totalH);
            if (draggingScrollbar) scrollToMouse(my);
            scroll = ClickGuiMath.clamp(scroll, -maxScroll, 0f);
            smoothedScroll = ScalarInterpolation.lerpClampedNativePrecision(smoothedScroll, scroll, draggingScrollbar ? 0.55f : 0.2f);
            smoothedScroll = ScalarInterpolation.snapWithinIeee(smoothedScroll, scroll, draggingScrollbar ? 0.01f : 0.05f);
            renderSettingRows(mx, my, palette);
            renderScrollbar(palette);
        }

        renderHeader(mx, my, palette, selected, searchActive, pad);
        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MAIN_SETTINGS, overlayHost)) {
            overlayHost.render(mx, my);
        }
        if (diffPanel.isActive()) {
            float dx = rightX + 4f;
            float dy = rightY + 4f;
            float dw = Math.max(1f, rightW - 8f);
            float dh = Math.max(1f, rightH - 8f);
            diffPanel.render(dx, dy, dw, dh, diffProfile, diffResult, diffError, palette);
            if (!diffPanel.isActive()) {
                diffResult = null;
                diffError = null;
                diffProfile = null;
            }
        }
        if (openPopover != Popover.NONE) renderPopover(mx, my, palette);
    }

    private void renderSettingRows(float mx, float my, SettingsGuiPalette palette) {
        settingHits.clear();
        boolean pointerInContent = ClickGuiMath.insideRect(mx, my, contentX, contentY, contentW, contentH)
                && !overlayHost.hasActiveOverlay() && openPopover == Popover.NONE && !diffPanel.isActive();
        boolean clipped = ScissorFunction.pushRaw(contentX, contentY, contentW, contentH);
        try {
            float y = contentY + smoothedScroll;
            try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MAIN_SETTINGS, overlayHost)) {
                for (RowEntry entry : rows) {
                    float h = entry.height();
                    if (entry instanceof GroupHeaderRow header) {
                        if (h > 0.5f && y + h >= contentY - 2f && y <= contentY + contentH + 2f) {
                            renderGroupHeader(header, contentX, y, contentW, h, palette);
                        }
                    } else if (entry instanceof SettingRow row) {
                        Setting setting = row.setting();
                        if (h > 0.5f) {
                            settingHits.add(new SettingHit(setting, contentX, y, contentW, h));
                            if (y + h >= contentY - 2f && y <= contentY + contentH + 2f) {
                                float fullH = Math.max(h, row.fullHeight());
                                float renderY = y - (fullH - h) * 0.5f;
                                float settingW = Math.max(40f, contentW - RESET_GUTTER);
                                boolean partialReveal = h < fullH - Math.max(0.75f, 1.5f);
                                boolean rowClip = false;
                                if (partialReveal) {
                                    float bleed = Math.min(4f, Math.max(0.5f, h * 0.10f));
                                    rowClip = ScissorFunction.pushRaw(contentX - bleed, y - bleed,
                                            contentW + bleed * 2f, h + bleed * 2f);
                                }
                                try {
                                    setting.renderSafely(contentX, renderY, settingW, mx, my);
                                } finally {
                                    if (rowClip) ScissorFunction.pop();
                                }
                                boolean rowHovered = pointerInContent
                                        && ClickGuiMath.insideRect(mx, my, contentX, y, contentW, h);
                                ConfigValue<?> value = setting.getConfigValue();
                                boolean nonDefault = value != null && !SettingResetController.isDefault(value);
                                if (rowHovered) {
                                    hoveredSetting = setting;
                                    hoveredSettingSectionId = selectedId;
                                    boolean inGutter = mx >= contentX + contentW - RESET_GUTTER + 1f;
                                    if (inGutter && nonDefault) hoveredResetSetting = setting;
                                }
                                if (nonDefault) {
                                    boolean gutterHover = rowHovered && hoveredResetSetting == setting;
                                    float ax = contentX + contentW - 21f;
                                    float ay = renderY + fullH * 0.5f - 6.5f;
                                    int arrowColor = gutterHover
                                            ? SettingsGuiPalette.mix(palette.panelText(), Theme.theme().accentSoft(), 0.5f)
                                            : SettingsGuiPalette.withAlpha(palette.panelMuted(), setting.isAvailable() ? 180 : 95);
                                    if (gutterHover) SystemCursor.set(SystemCursor.CursorType.HAND);
                                    CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of("rotate-ccw",
                                            ax, ay, 13f, 13f, SvgRenderOptions.overrideColor(arrowColor)));
                                }
                                if (highlightedSettingId != null && highlightedSettingId.equals(setting.getName())
                                        && System.currentTimeMillis() < highlightSettingUntilMs) {
                                    float remaining = (highlightSettingUntilMs - System.currentTimeMillis())
                                            / (float) HIGHLIGHT_DURATION_MS;
                                    int alpha = Math.round(175f * Math.max(0f, Math.min(1f, remaining)));
                                    LayoutRender2D.drawRoundedRectStroke(contentX, renderY + 1f, settingW,
                                            Math.max(8f, fullH - 4f), 9f, 1.1f,
                                            SettingsGuiPalette.withAlpha(Theme.theme().accent(), alpha));
                                }
                            }
                        }
                    }
                    y += h + entry.gap();
                }
            }
        } finally {
            if (clipped) ScissorFunction.pop();
        }
    }

    private void renderGroupHeader(GroupHeaderRow header, float x, float y, float w, float h, SettingsGuiPalette palette) {
        float alpha = clamp(h / GROUP_HEADER_H, 0f, 1f);
        TextRenderer medium = BuiltinFontCatalog.ONEST_MEDIUM.renderer();
        TextRenderer regular = BuiltinFontCatalog.ONEST_REGULAR.renderer();
        float size = 10.4f;
        float ty = y + (h - LayoutRender2D.textHeight(medium, size)) * 0.5f - 1f;
        String label = header.label();
        LayoutRender2D.drawText(medium, label, x + 2f, ty, size,
                SettingsGuiPalette.withAlpha(SettingsGuiPalette.mix(palette.panelMuted(), palette.panelText(), 0.35f),
                        Math.round(205 * alpha)), false);
        float labelW = LayoutRender2D.textWidth(medium, label, size);
        String count = "(" + header.count() + ")";
        float countW = LayoutRender2D.textWidth(regular, count, 9.2f);
        LayoutRender2D.drawText(regular, count, x + 2f + labelW + 5f, ty + 0.8f, 9.2f,
                SettingsGuiPalette.withAlpha(palette.panelMuted(), Math.round(130 * alpha)), false);
        float lineX = x + 2f + labelW + 5f + countW + 9f;
        float lineW = Math.max(0f, x + w - 4f - lineX);
        if (lineW > 4f) {
            LayoutRender2D.rectQuad(lineX, y + h * 0.5f, lineW, 1f,
                    SettingsGuiPalette.withAlpha(palette.menuLineLow(), Math.round(70 * alpha)),
                    SettingsGuiPalette.withAlpha(palette.menuLineMid(), Math.round(105 * alpha)),
                    SettingsGuiPalette.withAlpha(palette.menuLineMid(), Math.round(105 * alpha)),
                    SettingsGuiPalette.withAlpha(palette.menuLineLow(), Math.round(70 * alpha)));
        }
    }

    private void renderSearchResults(float mx, float my, SettingsGuiPalette palette, float totalH) {
        searchHits.clear();
        TextRenderer medium = BuiltinFontCatalog.ONEST_MEDIUM.renderer();
        TextRenderer regular = BuiltinFontCatalog.ONEST_REGULAR.renderer();
        if (searchMatches.isEmpty()) {
            updateScrollbarMetrics(0f, 0f);
            String query = ClickGuiSearch.getText();
            String empty = ClickGuiI18n.tr("clickgui.settings.main.search.empty",
                    "No settings match \"%s\"", query == null ? "" : query.trim());
            String fitted = LayoutRender2D.fitText(regular, empty, 12.4f, Math.max(40f, contentW - 20f));
            float tw = LayoutRender2D.textWidth(regular, fitted, 12.4f);
            LayoutRender2D.drawText(regular, fitted, contentX + (contentW - tw) * 0.5f,
                    contentY + Math.min(60f, contentH * 0.35f), 12.4f,
                    SettingsGuiPalette.withAlpha(palette.panelMuted(), 220), false);
            return;
        }
        int size = searchMatches.size();
        searchSelected = Math.max(0, Math.min(searchSelected, size - 1));
        float maxScroll = Math.max(0f, totalH - contentH);
        if (draggingScrollbar) {
            scrollToMouse(ClickGuiRenderer.getMouseY());
        } else {
            float selectedTop = searchSelected * (SEARCH_ROW_H + SEARCH_ROW_GAP);
            float selectedBottom = selectedTop + SEARCH_ROW_H;
            float viewTop = -scroll;
            float viewBottom = viewTop + contentH;
            if (selectedTop < viewTop) scroll = -selectedTop;
            else if (selectedBottom > viewBottom) scroll = -(selectedBottom - contentH);
        }
        scroll = ClickGuiMath.clamp(scroll, -maxScroll, 0f);
        smoothedScroll = ScalarInterpolation.lerpClampedNativePrecision(smoothedScroll, scroll, draggingScrollbar ? 0.55f : 0.24f);
        smoothedScroll = ScalarInterpolation.snapWithinIeee(smoothedScroll, scroll, draggingScrollbar ? 0.01f : 0.05f);
        updateScrollbarMetrics(maxScroll, totalH);

        boolean pointer = ClickGuiMath.insideRect(mx, my, contentX, contentY, contentW, contentH)
                && !overlayHost.hasActiveOverlay() && openPopover == Popover.NONE && !diffPanel.isActive();
        boolean clipped = ScissorFunction.pushRaw(contentX, contentY, contentW, contentH);
        try {
            float y = contentY + smoothedScroll;
            for (int i = 0; i < size; i++) {
                SettingsSearch.Match match = searchMatches.get(i);
                boolean onScreen = y + SEARCH_ROW_H >= contentY - 2f && y <= contentY + contentH + 2f;
                if (onScreen) {
                    float rowX = contentX;
                    float rowY = y;
                    float rowW = contentW;
                    float rowH = SEARCH_ROW_H;
                    searchHits.add(new SearchHit(i, rowX, rowY, rowW, rowH));
                    boolean hovered = pointer && ClickGuiMath.insideRect(mx, my, rowX, rowY, rowW, rowH);
                    if (hovered) {
                        hoveredSearchMatch = match;
                        SystemCursor.set(SystemCursor.CursorType.HAND);
                    }
                    boolean selected = i == searchSelected;
                    float anim = stepHover("search:" + i, hovered || selected);
                    int bgA = selected
                            ? SettingsGuiPalette.withAlpha(palette.menuCategorySelectedLeft(), 150)
                            : LayoutRender2D.alpha(palette.moduleCardTop(), 0.38f + anim * 0.30f);
                    int bgB = selected
                            ? SettingsGuiPalette.withAlpha(SettingsGuiPalette.mix(palette.menuCategorySelectedRight(),
                                    Theme.theme().accent(), 0.05f), 160)
                            : LayoutRender2D.alpha(palette.moduleCardBottom(), 0.34f + anim * 0.28f);
                    LayoutRender2D.roundedQuad(rowX, rowY, rowW, rowH, 10f, bgA, bgB, bgB, bgA);
                    int strokeColor = selected
                            ? SettingsGuiPalette.withAlpha(Theme.theme().accent(), 150)
                            : SettingsGuiPalette.withAlpha(palette.panelStroke(), Math.round(80 + anim * 80));
                    LayoutRender2D.roundedStroke(rowX, rowY, rowW, rowH, 10f, selected ? 1.1f : 0.8f, strokeColor);

                    Section section = sectionsById.get(match.sectionId());
                    String iconId = section != null ? section.contributor().icon() : "search";
                    LayoutRender2D.drawRoundedRect(rowX + 9f, rowY + 9f, 28f, 28f, 8f,
                            SettingsGuiPalette.withAlpha(palette.panelPillBase(), 150));
                    CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(iconId,
                            rowX + 16f, rowY + 16f, 14f, 14f,
                            SvgRenderOptions.overrideColor(selected
                                    ? SettingsGuiPalette.mix(palette.panelText(), Theme.theme().accentSoft(), 0.35f)
                                    : SettingsGuiPalette.mix(palette.panelMuted(), palette.panelText(), 0.45f))));

                    String title = match.sectionLevel() ? match.sectionTitle() : match.settingTitle();
                    if (title == null || title.isBlank()) title = MainSettingsText.humanize(match.settingKey());
                    float titleMax = Math.max(40f, rowW - 52f);
                    LayoutRender2D.drawText(medium, LayoutRender2D.fitText(medium, title, 12.2f, titleMax),
                            rowX + 45f, rowY + 7f, 12.2f, palette.panelText(), false);
                    String sub;
                    if (match.sectionLevel()) {
                        String badge = ClickGuiI18n.tr("clickgui.settings.main.search.section_badge", "Section");
                        String desc = match.settingDescription();
                        sub = desc == null || desc.isBlank() ? badge : badge + " — " + desc;
                    } else {
                        String desc = match.settingDescription();
                        String sectionTitle = match.sectionTitle() == null ? "" : match.sectionTitle();
                        sub = desc == null || desc.isBlank() ? sectionTitle : sectionTitle + " — " + desc;
                    }
                    LayoutRender2D.drawText(regular, LayoutRender2D.fitText(regular, sub, 9.8f, titleMax),
                            rowX + 45f, rowY + 25.5f, 9.8f,
                            SettingsGuiPalette.withAlpha(palette.panelMuted(), 225), false);
                }
                y += SEARCH_ROW_H + SEARCH_ROW_GAP;
            }
        } finally {
            if (clipped) ScissorFunction.pop();
        }
        renderScrollbar(palette);
    }

    // Header, action buttons and help line

    private void renderHeader(float mx, float my, SettingsGuiPalette palette, Section selected,
                              boolean searchActive, float pad) {
        actionHits.clear();
        float btn = ACTION_BTN;
        float btnY = rightY + 12f;
        float bx = rightX + rightW - pad - btn;
        float leftMost = rightX + rightW - pad;
        presetsButton = new Rect(bx, btnY, btn, btn);
        leftMost = Math.min(leftMost, presetsButton.x());
        bx -= btn + ACTION_GAP;
        toolsButton = new Rect(bx, btnY, btn, btn);
        leftMost = Math.min(leftMost, toolsButton.x());
        bx -= btn + ACTION_GAP;
        boolean canReset = selected != null && !searchActive && sectionHasNonDefault(selected);
        boolean armed = canReset && selectedId.equals(armedSectionResetId)
                && System.currentTimeMillis() < armedSectionResetUntilMs;
        if (canReset) {
            resetButton = new Rect(bx, btnY, btn, btn);
            leftMost = Math.min(leftMost, resetButton.x());
        } else {
            resetButton = Rect.ZERO;
        }
        float textX = rightX + pad;
        float textMaxW = Math.max(80f, leftMost - textX - 10f);

        boolean suppressHover = diffPanel.isActive();
        if (!suppressHover) {
            if (presetsButton.contains(mx, my)) {
                hoveredActionHint = ClickGuiI18n.tr("clickgui.settings.main.action.presets", "Apply a settings preset");
            } else if (toolsButton.contains(mx, my)) {
                hoveredActionHint = ClickGuiI18n.tr("clickgui.settings.main.action.tools",
                        "Settings tools: save, diff, import and export");
            } else if (resetButton.w() > 0 && resetButton.contains(mx, my)) {
                hoveredActionHint = armed
                        ? ClickGuiI18n.tr("clickgui.settings.main.reset.section_arm", "Click again to reset %s", selected.title())
                        : ClickGuiI18n.tr("clickgui.settings.main.action.reset_section", "Reset this section to defaults");
            }
        }

        renderActionButton(presetsButton, "presets", "layers", openPopover == Popover.PRESETS, false, palette, mx, my);
        actionHits.add(new ActionHit("presets", presetsButton.x(), presetsButton.y(), presetsButton.w(), presetsButton.h()));
        renderActionButton(toolsButton, "tools", "sliders-horizontal", openPopover == Popover.TOOLS, false, palette, mx, my);
        actionHits.add(new ActionHit("tools", toolsButton.x(), toolsButton.y(), toolsButton.w(), toolsButton.h()));
        if (resetButton.w() > 0) {
            renderActionButton(resetButton, "reset_section", "rotate-ccw", false, armed, palette, mx, my);
            actionHits.add(new ActionHit("reset_section", resetButton.x(), resetButton.y(), resetButton.w(), resetButton.h()));
        }

        LayoutRender2D.rectQuad(rightX + pad, rightY + 54f, rightW - pad * 2f, 1f,
                LayoutRender2D.alpha(palette.menuLineLow(), 0.55f),
                LayoutRender2D.alpha(palette.menuLineStrong(), 0.82f),
                LayoutRender2D.alpha(palette.menuLineStrong(), 0.82f),
                LayoutRender2D.alpha(palette.menuLineLow(), 0.55f));

        String title;
        String icon;
        if (searchActive) {
            title = ClickGuiI18n.tr("clickgui.settings.main.search.title", "Search results");
            icon = "search";
        } else if (selected != null) {
            title = selected.title();
            icon = selected.contributor().icon();
        } else {
            title = ClickGuiI18n.tr("clickgui.settings.tab.main_settings", "Main Settings");
            icon = null;
        }
        TextRenderer medium = BuiltinFontCatalog.ONEST_MEDIUM.renderer();
        TextRenderer regular = BuiltinFontCatalog.ONEST_REGULAR.renderer();
        float titleSize = 16.6f;
        float titleY = rightY + 11f;
        float headerTextX = textX;
        if (icon != null) {
            float iconSize = 18f;
            CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(icon, textX, titleY - 1f, iconSize, iconSize,
                    SvgRenderOptions.overrideColor(LayoutRender2D.alpha(palette.menuHeaderText(), 0.92f))));
            headerTextX += iconSize + 10f;
        }
        float titleMax = Math.max(40f, textX + textMaxW - headerTextX);
        LayoutRender2D.drawText(medium, LayoutRender2D.fitText(medium, title, titleSize, titleMax),
                headerTextX, titleY, titleSize, palette.menuHeaderText(), false);

        HelpLine help = computeHelp(selected, searchActive, palette);
        if (help.text() != null && !help.text().isBlank()) {
            LayoutRender2D.drawText(regular,
                    LayoutRender2D.fitText(regular, help.text(), 11.0f, textMaxW),
                    textX, rightY + 34f, 11.0f, help.color(), false);
        }
    }

    private record HelpLine(String text, int color) { }

    private HelpLine computeHelp(Section selected, boolean searchActive, SettingsGuiPalette palette) {
        if (statusMessage != null) {
            return new HelpLine(statusMessage,
                    SettingsGuiPalette.mix(palette.panelText(), Theme.theme().accentSoft(), 0.42f));
        }
        if (hoveredResetSetting != null) {
            return new HelpLine(ClickGuiI18n.tr("clickgui.settings.main.reset.setting_hint",
                    "LMB arrow or RMB row - reset to default"), Theme.theme().accentSoft());
        }
        if (hoveredActionHint != null) {
            return new HelpLine(hoveredActionHint, SettingsGuiPalette.mix(palette.panelMuted(), palette.panelText(), 0.55f));
        }
        int muted = SettingsGuiPalette.withAlpha(palette.panelMuted(), 232);
        if (searchActive) {
            if (hoveredSearchMatch != null) {
                String desc = hoveredSearchMatch.settingDescription();
                if (desc != null && !desc.isBlank()) return new HelpLine(desc, muted);
                if (hoveredSearchMatch.sectionTitle() != null) return new HelpLine(hoveredSearchMatch.sectionTitle(), muted);
            }
            return new HelpLine(ClickGuiI18n.tr("clickgui.settings.main.search.hint",
                    "Type to filter; Up/Down select, Enter jump, Esc clears"), muted);
        }
        if (hoveredSetting != null) {
            String sectionId = hoveredSettingSectionId == null ? selectedId : hoveredSettingSectionId;
            String desc = MainSettingsText.settingDescription(sectionId, hoveredSetting);
            Reason blocking = null;
            try {
                blocking = hoveredSetting.getBlockingReason();
            } catch (RuntimeException ignored) {
            }
            if (blocking != null) {
                String reason = ConfigLang.localizeReason(blocking);
                String text = desc == null || desc.isBlank() ? reason : desc + " — " + reason;
                return new HelpLine(text, WARN_COLOR);
            }
            return new HelpLine(desc, muted);
        }
        if (selected != null) {
            return new HelpLine(MainSettingsText.sectionDescription(selected.id(), selected.title()), muted);
        }
        return new HelpLine("", muted);
    }

    private void renderActionButton(Rect rect, String key, String icon, boolean active, boolean armed,
                                    SettingsGuiPalette palette, float mx, float my) {
        if (rect.w() <= 0f) return;
        boolean hovered = ClickGuiMath.insideRect(mx, my, rect.x(), rect.y(), rect.w(), rect.h());
        float anim = stepHover("action:" + key, hovered);
        if (hovered) SystemCursor.set(SystemCursor.CursorType.HAND);
        int bgA = SettingsGuiPalette.withAlpha(SettingsGuiPalette.mix(palette.controlSurface(), palette.menuCategoryHoverLeft(), 0.5f),
                Math.round(66 + anim * 92));
        int bgB = SettingsGuiPalette.withAlpha(SettingsGuiPalette.mix(palette.controlSurface(), palette.menuCategoryHoverRight(), 0.5f),
                Math.round(58 + anim * 92));
        LayoutRender2D.roundedQuad(rect.x(), rect.y(), rect.w(), rect.h(), 9f, bgA, bgB, bgB, bgA);
        int stroke = armed
                ? LayoutRender2D.alpha(0xFFFF6B6B, 0.9f)
                : SettingsGuiPalette.withAlpha(palette.panelStroke(), Math.round(105 + anim * 95));
        LayoutRender2D.roundedStroke(rect.x(), rect.y(), rect.w(), rect.h(), 9f, armed ? 1.2f : 0.9f, stroke);
        int accent = Theme.theme().accent();
        int iconColor = armed ? 0xFFFF8A8A
                : SettingsGuiPalette.mix(palette.panelMuted(), palette.panelText(), 0.45f + anim * 0.55f);
        if (active && !armed) iconColor = SettingsGuiPalette.mix(iconColor, accent, 0.55f);
        float iconSize = 15f;
        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(icon,
                rect.x() + (rect.w() - iconSize) * 0.5f, rect.y() + (rect.h() - iconSize) * 0.5f,
                iconSize, iconSize, SvgRenderOptions.overrideColor(iconColor)));
    }

    // Popovers

    private record ToolEntry(String id, String icon, String title, String description) { }

    private List<ToolEntry> toolEntries() {
        return List.of(
                new ToolEntry("save", "save",
                        ClickGuiI18n.tr("clickgui.settings.main.tools.save_snapshot", "Save snapshot"),
                        ClickGuiI18n.tr("clickgui.settings.main.tools.save_snapshot.desc",
                                "Save current modules as a new profile.")),
                new ToolEntry("export", "arrow-up-from-line",
                        ClickGuiI18n.tr("clickgui.settings.main.tools.export", "Export profile..."),
                        ClickGuiI18n.tr("clickgui.settings.main.tools.export.desc",
                                "Save the latest profile to a .cbcfg file.")),
                new ToolEntry("import", "download",
                        ClickGuiI18n.tr("clickgui.settings.config.hint.import", "Import .cbcfg file"),
                        ClickGuiI18n.tr("clickgui.settings.main.tools.import.desc",
                                "Import and validate a .cbcfg file.")),
                new ToolEntry("diff", "diff",
                        ClickGuiI18n.tr("clickgui.settings.config.hint.diff", "Compare with current config"),
                        ClickGuiI18n.tr("clickgui.settings.main.tools.diff.desc",
                                "Compare the latest saved profile with current settings.")),
                new ToolEntry("folder", "folder-open",
                        ClickGuiI18n.tr("clickgui.settings.config.hint.folder", "Open profiles folder"),
                        ClickGuiI18n.tr("clickgui.settings.main.tools.folder.desc",
                                "Open the profiles directory in the file manager."))
        );
    }

    private void renderPopover(float mx, float my, SettingsGuiPalette palette) {
        popoverHits.clear();
        boolean presets = openPopover == Popover.PRESETS;
        Rect anchor = presets ? presetsButton : toolsButton;
        if (anchor.w() <= 0f) anchor = new Rect(rightX + rightW - CONTENT_PAD - ACTION_BTN, rightY + 12f, ACTION_BTN, ACTION_BTN);
        float width = Math.min(presets ? 306f : 264f, Math.max(160f, rightW - CONTENT_PAD * 2f));
        float x = clamp(anchor.x() + anchor.w() - width, rightX + CONTENT_PAD, rightX + rightW - CONTENT_PAD - width);
        List<ToolEntry> tools = presets ? List.of() : toolEntries();
        int count = presets ? SettingsPresets.ALL.size() : tools.size();
        float headerH = 48f;
        float rowH = presets ? 54f : 38f;
        float height = headerH + count * rowH + 8f;
        float y = anchor.y() + anchor.h() + 6f;
        if (y + height > rightY + rightH - 8f) y = Math.max(rightY + 8f, anchor.y() - height - 6f);
        popoverX = x;
        popoverY = y;
        popoverW = width;
        popoverH = height;
        int bgA = SettingsGuiPalette.withAlpha(SettingsGuiPalette.mix(palette.panelBgLeft(), palette.controlSurface(), 0.32f), 250);
        int bgB = SettingsGuiPalette.withAlpha(SettingsGuiPalette.mix(palette.panelBgRight(), palette.controlSurface(), 0.32f), 250);
        LayoutRender2D.roundedQuad(x, y, width, height, 12f, bgA, bgB, bgB, bgA);
        LayoutRender2D.roundedStroke(x, y, width, height, 12f, 1f,
                SettingsGuiPalette.withAlpha(palette.glassEdgeStrong(), 160));
        TextRenderer medium = BuiltinFontCatalog.ONEST_MEDIUM.renderer();
        TextRenderer regular = BuiltinFontCatalog.ONEST_REGULAR.renderer();
        String title = presets
                ? ClickGuiI18n.tr(SettingsPresets.KEY_TITLE, "Presets")
                : ClickGuiI18n.tr("clickgui.settings.main.tools.title", "Settings tools");
        LayoutRender2D.drawText(medium, title, x + 14f, y + 9f, 12.6f, palette.panelText(), false);
        String hint = presets
                ? ClickGuiI18n.tr(SettingsPresets.KEY_HINT,
                        "Apply a curated set of global settings. Unrelated settings stay untouched.")
                : ClickGuiI18n.tr("clickgui.settings.main.tools.hint",
                        "Save, diff, import and export configuration profiles.");
        LayoutRender2D.drawText(regular, LayoutRender2D.fitText(regular, hint, 9.6f, width - 28f),
                x + 14f, y + 26f, 9.6f, SettingsGuiPalette.withAlpha(palette.panelMuted(), 222), false);
        LayoutRender2D.rectQuad(x + 12f, y + headerH - 4f, width - 24f, 1f,
                SettingsGuiPalette.withAlpha(palette.menuLineLow(), 110),
                SettingsGuiPalette.withAlpha(palette.menuLineStrong(), 150),
                SettingsGuiPalette.withAlpha(palette.menuLineStrong(), 150),
                SettingsGuiPalette.withAlpha(palette.menuLineLow(), 110));

        float rowY = y + headerH;
        if (presets) {
            for (SettingsPresets.Preset preset : SettingsPresets.ALL) {
                float rowX = x + 6f;
                float rw = width - 12f;
                float rh = rowH - 4f;
                boolean hovered = ClickGuiMath.insideRect(mx, my, rowX, rowY, rw, rh);
                if (hovered) SystemCursor.set(SystemCursor.CursorType.HAND);
                float anim = stepHover("preset:" + preset.id(), hovered);
                if (anim > 0.01f) {
                    LayoutRender2D.roundedQuad(rowX, rowY, rw, rh, 8f,
                            LayoutRender2D.alpha(palette.menuCategoryHoverLeft(), anim * 0.62f),
                            LayoutRender2D.alpha(palette.menuCategoryHoverRight(), anim * 0.62f),
                            LayoutRender2D.alpha(palette.menuCategoryHoverRight(), anim * 0.62f),
                            LayoutRender2D.alpha(palette.menuCategoryHoverLeft(), anim * 0.62f));
                }
                String pTitle = ClickGuiI18n.tr(preset.titleKey(), preset.fallbackTitle());
                LayoutRender2D.drawText(medium, pTitle, x + 16f, rowY + 7f, 11.8f, palette.panelText(), false);
                String desc = ClickGuiI18n.tr(preset.descriptionKey(), preset.fallbackDescription());
                LayoutRender2D.drawText(regular, LayoutRender2D.fitText(regular, desc, 9.6f, width - 62f),
                        x + 16f, rowY + 24f, 9.6f, SettingsGuiPalette.withAlpha(palette.panelMuted(), 225), false);
                CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of("chevron-right",
                        x + width - 27f, rowY + (rh - 13f) * 0.5f, 13f, 13f,
                        SvgRenderOptions.overrideColor(SettingsGuiPalette.mix(palette.panelMuted(),
                                Theme.theme().accentSoft(), 0.35f + anim * 0.45f))));
                popoverHits.add(new PopoverHit("preset:" + preset.id(), rowX, rowY, rw, rh));
                rowY += rowH;
            }
        } else {
            for (ToolEntry tool : tools) {
                float rowX = x + 6f;
                float rw = width - 12f;
                float rh = rowH - 4f;
                boolean hovered = ClickGuiMath.insideRect(mx, my, rowX, rowY, rw, rh);
                if (hovered) SystemCursor.set(SystemCursor.CursorType.HAND);
                float anim = stepHover("tool:" + tool.id(), hovered);
                if (anim > 0.01f) {
                    LayoutRender2D.roundedQuad(rowX, rowY, rw, rh, 8f,
                            LayoutRender2D.alpha(palette.menuCategoryHoverLeft(), anim * 0.60f),
                            LayoutRender2D.alpha(palette.menuCategoryHoverRight(), anim * 0.60f),
                            LayoutRender2D.alpha(palette.menuCategoryHoverRight(), anim * 0.60f),
                            LayoutRender2D.alpha(palette.menuCategoryHoverLeft(), anim * 0.60f));
                }
                int iconColor = SettingsGuiPalette.mix(palette.panelMuted(), palette.panelText(), 0.45f + anim * 0.50f);
                CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(tool.icon(),
                        x + 16f, rowY + (rh - 14f) * 0.5f, 14f, 14f, SvgRenderOptions.overrideColor(iconColor)));
                LayoutRender2D.drawText(medium, LayoutRender2D.fitText(medium, tool.title(), 11.0f, width - 58f),
                        x + 38f, rowY + 4.5f, 11.0f, palette.panelText(), false);
                LayoutRender2D.drawText(regular, LayoutRender2D.fitText(regular, tool.description(), 9.3f, width - 58f),
                        x + 38f, rowY + 19f, 9.3f, SettingsGuiPalette.withAlpha(palette.panelMuted(), 222), false);
                popoverHits.add(new PopoverHit("tool:" + tool.id(), rowX, rowY, rw, rh));
                rowY += rowH;
            }
        }
    }

    private void triggerPopoverHit(String id) {
        if (id == null) return;
        openPopover = Popover.NONE;
        if (id.startsWith("preset:")) {
            applyPreset(SettingsPresets.byId(id.substring("preset:".length())));
            return;
        }
        switch (id) {
            case "tool:save" -> saveSnapshotQuick();
            case "tool:export" -> ConfigProfileQuickActions.exportLatest(ConfigProfileType.MODULES,
                    message -> {
                        setStatus(message);
                        GuiSound.BUTTON_YES.feedback(0.85);
                    },
                    this::setStatus);
            case "tool:import" -> ConfigProfileQuickActions.importFile(meta -> {
                setStatus(ClickGuiI18n.tr("clickgui.settings.config.status.imported", "Imported: %s", meta.name()));
                GuiSound.BUTTON_YES.feedback(0.85);
            }, this::setStatus);
            case "tool:diff" -> openDiffWithLatest();
            case "tool:folder" -> ConfigProfileQuickActions.openProfilesFolder();
            default -> { }
        }
    }

    private void handleHeaderAction(String key) {
        if (key == null) return;
        switch (key) {
            case "tools" -> {
                openPopover = openPopover == Popover.TOOLS ? Popover.NONE : Popover.TOOLS;
                GuiSound.BUTTON.feedback(0.7);
            }
            case "presets" -> {
                openPopover = openPopover == Popover.PRESETS ? Popover.NONE : Popover.PRESETS;
                GuiSound.BUTTON.feedback(0.7);
            }
            case "reset_section" -> handleSectionResetClick();
            default -> { }
        }
    }

    private void saveSnapshotQuick() {
        try {
            ConfigProfileMeta meta = ConfigProfileQuickActions.saveSnapshot(ConfigProfileType.MODULES);
            setStatus(ClickGuiI18n.tr("clickgui.settings.config.status.saved", "Saved: %s", meta.name()));
            GuiSound.BUTTON_YES.feedback(0.85);
        } catch (Exception failure) {
            DebugLog.error("Failed to save config profile", failure);
            setStatus(ClickGuiI18n.tr("clickgui.settings.config.status.save_failed", "Save failed"));
        }
    }

    private void applyPreset(SettingsPresets.Preset preset) {
        if (preset == null) return;
        String presetTitle = ClickGuiI18n.tr(preset.titleKey(), preset.fallbackTitle());
        try {
            SettingsPresets.ApplyResult result = SettingsPresets.apply(preset, MainConfigPresetTargets.resolver());
            for (Section section : sectionsById.values()) {
                for (Setting setting : section.settings()) {
                    if (setting == null) continue;
                    try {
                        setting.refreshFromValue();
                    } catch (RuntimeException ignored) {
                    }
                }
            }
            if (result.changed() > 0 && result.anyFailure()) {
                setStatus(ClickGuiI18n.tr(SettingsPresets.KEY_PARTIAL,
                        "Applied %s with %s issue(s)", presetTitle, result.failures().size()));
                GuiSound.CHANGE_MODE.feedback(0.75);
            } else if (result.changed() > 0) {
                setStatus(ClickGuiI18n.tr(SettingsPresets.KEY_APPLIED,
                        "Applied %s: %s changed", presetTitle, result.changed()));
                GuiSound.BUTTON_YES.feedback(0.85);
            } else if (result.anyFailure()) {
                setStatus(ClickGuiI18n.tr(SettingsPresets.KEY_PARTIAL,
                        "Applied %s with %s issue(s)", presetTitle, result.failures().size()));
                GuiSound.BOOLEAN_OFF.feedback(0.75);
            } else {
                setStatus(ClickGuiI18n.tr(SettingsPresets.KEY_UNCHANGED, "Already applied: %s", presetTitle));
                GuiSound.BUTTON.feedback(0.7);
            }
        } catch (RuntimeException failure) {
            DebugLog.error("Failed to apply settings preset", failure);
            setStatus(ClickGuiI18n.tr(SettingsPresets.KEY_FAILED, "Could not apply preset %s", presetTitle));
        }
    }

    // Config diff drawer

    private void openDiffWithLatest() {
        ConfigProfileMeta latest = ConfigProfileQuickActions.latest(ConfigProfileType.MODULES);
        if (latest == null) {
            setStatus(ClickGuiI18n.tr("clickgui.settings.main.tools.diff_none",
                    "No saved profile yet - save a snapshot first"));
            return;
        }
        try {
            diffProfile = latest;
            diffResult = ConfigProfileService.INSTANCE.diffWithCurrent(latest.type(), latest.getId());
            diffError = null;
            diffPanel.open();
            diffPanel.resetScroll();
            setStatus(diffResult.isEmpty()
                    ? ClickGuiI18n.tr("clickgui.settings.config.status.no_differences", "No differences")
                    : ClickGuiI18n.tr("clickgui.settings.config.status.diff_count", "Diff: %s changes",
                    diffResult.valueChangeCount()));
        } catch (Exception failure) {
            diffResult = null;
            diffError = failure.getMessage();
            diffPanel.open();
            diffPanel.resetScroll();
            setStatus(ClickGuiI18n.tr("clickgui.settings.config.status.diff_failed", "Diff failed"));
            DebugLog.error("Failed to diff config profile", failure);
        }
    }

    private void overwriteDiffProfile() {
        ConfigProfileMeta displayed = diffProfile;
        if (displayed == null || !diffPanel.isOpen()) return;
        try {
            diffPanel.close();
            ConfigProfileMeta updated = ConfigProfileService.INSTANCE.overwriteCurrent(displayed).meta();
            diffProfile = updated;
            diffResult = null;
            diffError = null;
            setStatus(ClickGuiI18n.tr("clickgui.settings.config.status.overwritten",
                    "Overwritten: %s", updated.name()));
            GuiSound.BUTTON_YES.feedback(0.85);
        } catch (Exception failure) {
            DebugLog.error("Failed to overwrite config profile", failure);
            setStatus(ClickGuiI18n.tr("clickgui.settings.config.status.overwrite_failed", "Overwrite failed"));
        }
    }

    private void closeDiff() {
        diffPanel.close();
        diffPanel.resetScroll();
        diffProfile = null;
        diffResult = null;
        diffError = null;
    }

    // Search

    private boolean clickedSearchActive() {
        String text = ClickGuiSearch.getText();
        return text != null && !text.isBlank();
    }

    private void refreshSearchIfNeeded(String searchText) {
        String query = searchText == null ? "" : searchText;
        long version = ClickGuiSearch.queryVersion();
        if (query.equals(lastSearchQuery) && version == lastSearchVersion) return;
        lastSearchQuery = query;
        lastSearchVersion = version;
        scroll = 0f;
        smoothedScroll = 0f;
        draggingScrollbar = false;
        searchSelected = 0;
        if (query.isBlank()) {
            searchMatches = List.of();
            return;
        }
        List<SettingsSearch.SectionDoc> docs = new ArrayList<>();
        for (Section section : orderedSections()) {
            List<SettingsSearch.SettingDoc> settingDocs = new ArrayList<>();
            String sectionDesc = MainSettingsText.sectionDescription(section.id(), section.title());
            for (Setting setting : section.settings()) {
                if (setting == null) continue;
                String title = setting.getDisplayName();
                String desc = MainSettingsText.settingDescription(section.id(), setting);
                List<String> options = optionTerms(setting);
                settingDocs.add(new SettingsSearch.SettingDoc(setting.getName(), title, desc, options));
            }
            docs.add(new SettingsSearch.SectionDoc(section.id(), section.title(), sectionDesc, settingDocs));
        }
        searchMatches = SettingsSearch.search(query, docs);
    }

    private List<String> optionTerms(Setting setting) {
        ConfigValue<?> value = setting.getConfigValue();
        if (!(value instanceof Selection<?> selection)) return List.of();
        List<String> terms = new ArrayList<>();
        try {
            for (Selection.Option<?> option : selection.options()) {
                if (option == null || option.id() == null) continue;
                if (!terms.contains(option.id())) terms.add(option.id());
                if (option.label() != null && !option.label().isBlank() && !terms.contains(option.label())) {
                    terms.add(option.label());
                }
                String localized = setting.getOptionDisplayName(option.id());
                if (localized != null && !localized.isBlank() && !terms.contains(localized)) terms.add(localized);
            }
        } catch (RuntimeException ignored) {
        }
        return terms;
    }

    private void clearSearch() {
        ClickGuiSearch.clearQuery();
        ClickGuiSearch.unfocus();
        lastSearchQuery = null;
        lastSearchVersion = -1L;
        searchMatches = List.of();
        searchSelected = 0;
        scroll = 0f;
        smoothedScroll = 0f;
        draggingScrollbar = false;
    }

    private void jumpToMatch(SettingsSearch.Match match) {
        if (match == null) return;
        if (sectionsById.containsKey(match.sectionId())) selectedId = match.sectionId();
        String focus = match.sectionLevel() ? null : match.settingKey();
        clearSearch();
        overlayHost.closeImmediately();
        openPopover = Popover.NONE;
        closeDiff();
        armedSectionResetId = null;
        armedSectionResetUntilMs = 0L;
        pendingFocusSetting = focus;
        GuiSound.CHANGE_MODE.feedback(0.70);
    }

    // Pins and reset actions

    private void togglePinSection(String sectionId) {
        boolean pinned = uiState.togglePin(sectionId);
        saveUiState();
        lastSearchVersion = -1L;
        GuiSound.BUTTON.feedback(0.7);
        Section section = sectionsById.get(sectionId);
        if (section != null) {
            setStatus(pinned
                    ? ClickGuiI18n.tr("clickgui.settings.main.pin.pinned", "Pinned: %s", section.title())
                    : ClickGuiI18n.tr("clickgui.settings.main.pin.unpinned", "Unpinned: %s", section.title()));
        }
    }

    private void movePinnedSection(String sectionId, int delta) {
        if (uiState.movePinned(sectionId, delta)) {
            saveUiState();
            lastSearchVersion = -1L;
            GuiSound.BUTTON.feedback(0.65);
        }
    }

    private boolean sectionHasNonDefault(Section section) {
        if (section == null) return false;
        for (Setting setting : section.settings()) {
            if (setting == null) continue;
            ConfigValue<?> value = setting.getConfigValue();
            if (value != null && !SettingResetController.isDefault(value)) return true;
        }
        return false;
    }

    private void handleSectionResetClick() {
        Section section = selectedSection();
        if (section == null) return;
        if (!sectionHasNonDefault(section)) {
            setStatus(ClickGuiI18n.tr("clickgui.settings.main.reset.section_none", "Section is already at defaults"));
            return;
        }
        long now = System.currentTimeMillis();
        if (selectedId.equals(armedSectionResetId) && now < armedSectionResetUntilMs) {
            performSectionReset(section);
            return;
        }
        armedSectionResetId = selectedId;
        armedSectionResetUntilMs = now + RESET_ARM_WINDOW_MS;
        setStatus(ClickGuiI18n.tr("clickgui.settings.main.reset.section_arm", "Click again to reset %s", section.title()));
        statusUntilMs = Math.max(statusUntilMs, armedSectionResetUntilMs);
        GuiSound.BUTTON.feedback(0.7);
    }

    private void performSectionReset(Section section) {
        armedSectionResetId = null;
        armedSectionResetUntilMs = 0L;
        List<ConfigValue<?>> values = new ArrayList<>();
        for (Setting setting : section.settings()) {
            if (setting != null && setting.getConfigValue() != null) values.add(setting.getConfigValue());
        }
        SettingOwner owner = section.contributor().owner();
        SettingResetController.SectionResetSummary summary;
        try {
            summary = SettingResetController.resetAll(values, () -> {
                try {
                    if (owner != null) owner.saveConfig();
                } catch (RuntimeException failure) {
                    DebugLog.warn("[Combatant][MainSettings] Failed to save reset section: %s", failure.getMessage());
                }
            });
        } catch (RuntimeException failure) {
            DebugLog.error("Failed to reset settings section", failure);
            setStatus(ClickGuiI18n.tr("clickgui.settings.main.reset.section_failed", "Could not reset section"));
            return;
        }
        for (Setting setting : section.settings()) {
            if (setting == null || setting.getConfigValue() == null) continue;
            try {
                setting.refreshFromValue();
            } catch (RuntimeException ignored) {
            }
        }
        if (summary.changed()) {
            if (summary.skipped() > 0) {
                setStatus(ClickGuiI18n.tr("clickgui.settings.main.reset.section_blocked",
                        "Reset %s, skipped %s blocked", summary.reset(), summary.skipped()));
            } else {
                setStatus(ClickGuiI18n.tr("clickgui.settings.main.reset.section_done",
                        "Section reset: %s changed", summary.reset()));
            }
            GuiSound.BIND_RESET.feedback(0.8);
        } else if (summary.blocked() > 0) {
            String reason = summary.blockingReasons().isEmpty() ? ""
                    : ConfigLang.localizeReason(summary.blockingReasons().get(0));
            setStatus(reason.isBlank()
                    ? ClickGuiI18n.tr("clickgui.settings.main.reset.section_blocked",
                    "Reset %s, skipped %s blocked", 0, summary.skipped())
                    : ClickGuiI18n.tr("clickgui.settings.main.reset.blocked", "Cannot reset: %s", reason));
            GuiSound.BOOLEAN_OFF.feedback(0.75);
        } else {
            setStatus(ClickGuiI18n.tr("clickgui.settings.main.reset.section_none", "Section is already at defaults"));
        }
    }

    private void resetSetting(Setting setting, Section section) {
        ConfigValue<?> value = setting == null ? null : setting.getConfigValue();
        if (value == null) {
            setStatus(ClickGuiI18n.tr("clickgui.settings.main.reset.unsupported", "This setting cannot be reset"));
            return;
        }
        SettingResetController.ResetResult result = SettingResetController.resetValue(value);
        switch (result.outcome()) {
            case APPLIED -> {
                try {
                    setting.refreshFromValue();
                } catch (RuntimeException ignored) {
                }
                try {
                    SettingOwner owner = setting.getParent();
                    if (owner == null && section != null) owner = section.contributor().owner();
                    if (owner != null) owner.saveConfig();
                } catch (RuntimeException failure) {
                    DebugLog.warn("[Combatant][MainSettings] Failed to save reset setting: %s", failure.getMessage());
                }
                setStatus(ClickGuiI18n.tr("clickgui.settings.main.reset.done",
                        "Reset to default: %s", setting.getDisplayName()));
                GuiSound.BIND_RESET.feedback(0.8);
            }
            case ALREADY_DEFAULT -> setStatus(ClickGuiI18n.tr(
                    "clickgui.settings.main.reset.already_default", "Already at default"));
            case BLOCKED -> {
                Reason reason = result.reason() != null ? result.reason() : value.blockingReason();
                String localized = reason == null ? "" : ConfigLang.localizeReason(reason);
                setStatus(ClickGuiI18n.tr("clickgui.settings.main.reset.blocked",
                        "Cannot reset: %s", localized));
            }
            case UNSUPPORTED -> setStatus(ClickGuiI18n.tr(
                    "clickgui.settings.main.reset.unsupported", "This setting cannot be reset"));
            case FAILED -> setStatus(ClickGuiI18n.tr(
                    "clickgui.settings.main.reset.failed", "Reset failed"));
        }
    }

    private void setStatus(String message) {
        statusMessage = message == null || message.isBlank() ? null : message;
        statusUntilMs = System.currentTimeMillis() + STATUS_DURATION_MS;
    }

    // Rows and scrolling

    private void buildRows() {
        rows.clear();
        Section section = selectedSection();
        List<Setting> settings = section == null ? null : section.settings();
        if (settings == null) return;
        List<SettingRow> visible = new ArrayList<>();
        try (SettingRenderContext.Scope ignored = SettingRenderContext.push(SettingRenderSurface.MAIN_SETTINGS, overlayHost)) {
            for (Setting setting : settings) {
                if (setting == null) continue;
                float anim = setting.updateVisibilitySafely();
                boolean targetVisible = setting.isVisibilityTargetVisibleSafely();
                if (!targetVisible && anim <= 0.01f) continue;
                float fullH = setting.getHeightSafely();
                float resolvedAnim = anim >= 0.985f ? 1f : anim;
                if (resolvedAnim <= 0.005f && fullH <= 0.5f) continue;
                visible.add(new SettingRow(setting, resolvedAnim, fullH, fullH * resolvedAnim, SETTING_GAP * resolvedAnim));
            }
        }
        for (SettingGrouping group : SettingGrouping.values()) {
            List<SettingRow> groupRows = new ArrayList<>();
            float maxAnim = 0f;
            for (SettingRow row : visible) {
                if (SettingGrouping.of(row.setting()) == group) {
                    groupRows.add(row);
                    if (row.anim() > maxAnim) maxAnim = row.anim();
                }
            }
            if (groupRows.isEmpty()) continue;
            String label = ClickGuiI18n.tr(group.translationKey(), group.fallbackLabel());
            rows.add(new GroupHeaderRow(group, label, groupRows.size(),
                    GROUP_HEADER_H * maxAnim, GROUP_HEADER_GAP * maxAnim));
            rows.addAll(groupRows);
        }
    }

    private float totalRowsHeight() {
        float out = 0f;
        for (int i = 0; i < rows.size(); i++) {
            RowEntry row = rows.get(i);
            out += row.height();
            if (i + 1 < rows.size()) out += row.gap();
        }
        return out;
    }

    private void updateScrollbarMetrics(float maxScroll, float totalH) {
        scrollbarVisible = maxScroll > 0f && totalH > contentH + 0.5f;
        scrollbarMaxScroll = maxScroll;
        if (!scrollbarVisible) {
            draggingScrollbar = false;
            scrollbarX = scrollbarY = scrollbarW = scrollbarH = scrollbarThumbY = scrollbarThumbH = 0f;
            return;
        }
        scrollbarW = 8f;
        scrollbarX = rightX + rightW - 20f;
        scrollbarY = contentY;
        scrollbarH = contentH;
        scrollbarThumbH = Math.max(36f, scrollbarH * (contentH / Math.max(contentH, totalH)));
        float ratio = scrollbarMaxScroll <= 0f ? 0f : (-smoothedScroll / scrollbarMaxScroll);
        scrollbarThumbY = scrollbarY + (scrollbarH - scrollbarThumbH) * ScalarInterpolation.clampIeee(ratio, 0f, 1f);
    }

    private void renderScrollbar(SettingsGuiPalette palette) {
        if (!scrollbarVisible) return;
        float mx = ClickGuiRenderer.getMouseX();
        float my = ClickGuiRenderer.getMouseY();
        if (isScrollbarHovered(mx, my) || draggingScrollbar) {
            SystemCursor.set(SystemCursor.CursorType.SCROLL);
        }
        LayoutRender2D.roundedQuad(scrollbarX, scrollbarY, scrollbarW, scrollbarH, 4f,
                palette.moduleScrollTrackA(), palette.moduleScrollTrackB(),
                palette.moduleScrollTrackB(), palette.moduleScrollTrackA());
        LayoutRender2D.roundedQuad(scrollbarX, scrollbarThumbY, scrollbarW, scrollbarThumbH, 4f,
                palette.moduleScrollHandleA(), palette.moduleScrollHandleB(),
                palette.moduleScrollHandleB(), palette.moduleScrollHandleA());
    }

    private boolean isScrollbarHovered(float mx, float my) {
        if (!scrollbarVisible) return false;
        float pad = 4f;
        return ClickGuiMath.insideRect(mx, my, scrollbarX - pad, scrollbarY - pad,
                scrollbarW + pad * 2f, scrollbarH + pad * 2f);
    }

    private void scrollToMouse(float my) {
        if (!scrollbarVisible || scrollbarMaxScroll <= 0f) return;
        float span = scrollbarH - scrollbarThumbH;
        if (span <= 0.5f) return;
        float thumbTop = ScalarInterpolation.clampIeee(my - scrollbarDragOffset, scrollbarY, scrollbarY + span);
        float ratio = (thumbTop - scrollbarY) / span;
        scroll = -scrollbarMaxScroll * ScalarInterpolation.clampIeee(ratio, 0f, 1f);
    }

    private float stepHover(String key, boolean hovered) {
        float current = hoverAnims.getOrDefault(key, 0f);
        float next = ScalarInterpolation.lerpClampedNativePrecision(current, hovered ? 1f : 0f, 0.22f);
        if (next < 0.004f) next = 0f;
        else if (next > 0.996f) next = 1f;
        hoverAnims.put(key, next);
        return next;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private void ensureSettings() {
        if (registryRevision != registry.revision()) rebuildSettings();
    }

    private void rebuildSettings() {
        String previousSelection = selectedId;
        sectionsById.clear();
        for (MainSettingsContributor contributor : registry.snapshot()) {
            String id = contributor.id() == null
                    ? ""
                    : contributor.id().trim().toLowerCase(Locale.ROOT);
            if (id.isEmpty()) continue;
            String title = ClickGuiI18n.tr(contributor.titleKey(), contributor.fallbackTitle());
            try {
                SettingOwner owner = contributor.owner();
                List<SettingDef> defs = contributor.settingDefs();
                if (owner == null || defs == null) continue;
                if (ErrorHandler.failure(contributor) != null) ErrorHandler.unregister(contributor);
                sectionsById.put(id, new Section(
                        id,
                        contributor,
                        title,
                        buildSettings(defs, owner, contributor.additionalSettings()),
                        contributor
                ));
            } catch (RuntimeException failure) {
                FailureIsolation.reportComponent(contributor, title, "settings", failure);
                sectionsById.put(id, new Section(
                        id,
                        contributor,
                        title,
                        SettingErrorView.withDiagnostics(contributor, List.of()),
                        contributor
                ));
            }
        }
        selectedId = sectionsById.containsKey(previousSelection)
                ? previousSelection
                : sectionsById.keySet().stream().findFirst().orElse("");
        categoryHoverAnim.keySet().retainAll(sectionsById.keySet());
        hoverAnims.clear();
        lastSearchQuery = null;
        lastSearchVersion = -1L;
        searchMatches = List.of();
        searchSelected = 0;
        registryRevision = registry.revision();
        resetScroll();
    }

    private Section selectedSection() {
        return sectionsById.get(selectedId);
    }

    private static boolean sectionFailed(Section section) {
        if (section == null) return false;
        if (ErrorHandler.failure(section.failureOwner()) != null) return true;
        for (Setting setting : section.settings()) {
            if (setting != null && SettingIsolation.settingFailure(setting) != null) return true;
        }
        return false;
    }

    private interface RowEntry {
        float height();

        float gap();
    }

    private record SettingRow(Setting setting, float anim, float fullHeight, float height, float gap) implements RowEntry { }

    private record GroupHeaderRow(SettingGrouping group, String label, int count, float height, float gap) implements RowEntry { }

    private record SettingHit(Setting setting, float x, float y, float w, float h) { }

    private record CategoryHit(String sectionId, float x, float y, float w, float h,
                               float pinX, float pinY, float pinW, float pinH,
                               boolean hasReorder,
                               float upX, float upY, float upW, float upH,
                               float downX, float downY, float downW, float downH) {
        boolean hasPin() {
            return pinW > 0f && pinH > 0f;
        }
    }

    private record SearchHit(int index, float x, float y, float w, float h) { }

    private record ActionHit(String key, float x, float y, float w, float h) { }

    private record PopoverHit(String id, float x, float y, float w, float h) { }

    private record NavEntry(boolean isHeader, String label, int count, Section section) { }

    private record Rect(float x, float y, float w, float h) {
        static final Rect ZERO = new Rect(0f, 0f, 0f, 0f);

        boolean contains(float mx, float my) {
            return w > 0f && h > 0f && ClickGuiMath.insideRect(mx, my, x, y, w, h);
        }
    }

    private record Section(String id, MainSettingsContributor contributor, String title,
                           List<Setting> settings, Object failureOwner) {
    }
}
