/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings;

import combatant.client.config.MainConfig;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.ClickGuiSearch;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.config.ConfigProfilesComponent;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.main.MainSettingsComponent;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.module.ModuleComponent;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.module.SettingsPanelComponent;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.other.BackgroundComponent;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.other.CategoryContainerComponent;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.other.SearchComponent;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.relations.RelationsComponent;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.theme.ThemeComponent;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.theme.ThemeEditorPreviewComponent;
import combatant.client.features.gui.clickgui.layout.screen.settings.render.SettingsCardTransition;
import combatant.client.features.gui.clickgui.sound.GuiSound;
import combatant.client.features.gui.clickgui.util.ClickGuiHintOverlay;
import combatant.client.features.gui.clickgui.util.ClickGuiI18n;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.theme.EditableClickGuiTheme;
import combatant.client.features.theme.Theme;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.runtime.animation.clock.FrameAnimationClock.VisualSource;
import combatant.client.util.FastFps;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.logo.LogoRenderer;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.locale.Language;

// TODO: Compose the current settings shell using shared navigation, search, module cards, settings panels and content hosts. Preserve logo, theme editor, preview interaction and lifecycle warp; remove manual screen-wide layout and event dispatch.
public final class MenuScreen {
    private static final float INPUT_READY_PROGRESS = 0.72f;
    private static final float MENU_W = 800f;
    private static final float MENU_H = 500f;
    private static final float CATEGORY_TRANSITION_DURATION_MS = 180f;
    private final LogoRenderer logo = new LogoRenderer("settings");
    private final BackgroundComponent backgroundComponent = new BackgroundComponent();
    private final CategoryContainerComponent categoryContainer = new CategoryContainerComponent();
    private final SearchComponent searchComponent = new SearchComponent();
    private final ModuleComponent moduleComponent = new ModuleComponent();
    private final ThemeComponent themeComponent = new ThemeComponent();
    private final ThemeEditorPreviewComponent themeEditorPreview = new ThemeEditorPreviewComponent();
    private final MainSettingsComponent mainSettingsComponent = new MainSettingsComponent();
    private final RelationsComponent relationsComponent = new RelationsComponent();
    private final ConfigProfilesComponent configProfilesComponent = new ConfigProfilesComponent();
    private final SettingsPanelComponent settingsPanel = new SettingsPanelComponent();
    private Category category = Category.HUD;
    private float menuX;
    private float menuY;
    private float menuW;
    private float menuH;
    private float shellX;
    private float shellY;
    private float shellW;
    private float shellH;
    private float categoryX;
    private float categoryY;
    private float searchX;
    private float searchY;
    private float menuMaskAnim = 0f;
    private float screenAnim = 0f;
    private float prismProgress = 1f;
    private float categoryTransition = 1f;
    private boolean openTarget = false;
    private EditableClickGuiTheme activeThemeEditor;
    private boolean cardsDirty = true;
    private Category cachedRawCategory;
    private Language cachedRawLanguage;
    private long cachedRawRefreshMs;
    private long cachedRawVersion;
    private List<ModuleComponent.CardEntry> cachedRawCards = List.of();
    private long cachedVisibleRawVersion = Long.MIN_VALUE;
    private long cachedVisibleQueryVersion = Long.MIN_VALUE;
    private List<ModuleComponent.CardEntry> cachedVisibleCards = List.of();
    private boolean suppressNextSlashChar = false;

    private static float easeOutCubic(float t) {
        t = ScalarInterpolation.clampIeee(t, 0.0f, 1.0f);
        float inv = 1.0f - t;
        return 1.0f - inv * inv * inv;
    }

    private static float easeOutQuint(float t) {
        t = ScalarInterpolation.clampIeee(t, 0.0f, 1.0f);
        float inv = 1.0f - t;
        return 1.0f - inv * inv * inv * inv * inv;
    }

    private static float smootherStep(float t) {
        t = ScalarInterpolation.clampIeee(t, 0.0f, 1.0f);
        return t * t * t * (t * (t * 6.0f - 15.0f) + 10.0f);
    }

    private static List<ModuleComponent.CardEntry> visibleEntries(List<ModuleComponent.CardEntry> src) {
        if (!ClickGuiSearch.hasQuery()) return src;
        List<ModuleComponent.CardEntry> out = new ArrayList<>();
        for (ModuleComponent.CardEntry e : src) {
            if (ClickGuiSearch.matches(e.title(), e.searchAliases())) out.add(e);
        }
        return out;
    }

    private List<ModuleComponent.CardEntry> visibleCardsForCategory() {
        long nowMs = System.currentTimeMillis();
        Language language = Language.getInstance();
        if (cardsDirty || cachedRawCategory != category || cachedRawLanguage != language
                || nowMs - cachedRawRefreshMs >= 200L) {
            cachedRawCards = MenuSettingsResolver.buildCards(category);
            cachedRawCategory = category;
            cachedRawLanguage = language;
            cachedRawRefreshMs = nowMs;
            cachedRawVersion++;
            cardsDirty = false;
        }
        long queryVersion = ClickGuiSearch.queryVersion();
        if (cachedVisibleRawVersion != cachedRawVersion || cachedVisibleQueryVersion != queryVersion) {
            cachedVisibleCards = visibleEntries(cachedRawCards);
            cachedVisibleRawVersion = cachedRawVersion;
            cachedVisibleQueryVersion = queryVersion;
        }
        return cachedVisibleCards;
    }

    public void clearScreens() {
    }

    public void markDirty() {
        cardsDirty = true;
    }

    public void open() {
        if (!openTarget) {
            prismProgress = 0f;
            categoryTransition = 0f;
        }
        cardsDirty = true;
        openTarget = true;
    }

    public void close() {
        openTarget = false;
        configProfilesComponent.unfocus();
        settingsPanel.mouseReleased(0f, 0f, 0);
        relationsComponent.resetScroll();
        activeThemeEditor = null;
        themeEditorPreview.reset();
        if (!ClickGuiRenderer.isClosingForExit()) {
            screenAnim = 0.0f;
        }
    }

    public boolean isVisible() {
        return openTarget || screenAnim > 0.001f;
    }

    public void render(float areaX, float areaY, float areaW, float areaH, float mx, float my) {
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        if (openTarget && prismProgress < 1f) {
            prismProgress = Math.min(1f, prismProgress + dt / 0.28f);
        }
        screenAnim = ScalarInterpolation.stepByRateIeee(screenAnim, openTarget ? 1.0f : 0.0f, dt, openTarget ? 8.5f : 7.2f);
        screenAnim = ScalarInterpolation.snapWithinIeee(screenAnim, openTarget ? 1.0f : 0.0f, 0.002f);
        if (screenAnim <= 0.001f && !openTarget) return;

        layout(areaX, areaY, areaW, areaH);
        SettingsGuiPalette palette = SettingsGuiPalette.at(shellX + shellW * 0.5f, shellY + shellH * 0.5f);
        boolean hudPanelActive = settingsPanel.shouldMaskMenu();
        float maskTarget = hudPanelActive ? 1f : 0f;
        menuMaskAnim = ScalarInterpolation.stepByRateIeee(menuMaskAnim, maskTarget, dt, 10f);
        menuMaskAnim = ScalarInterpolation.snapWithinIeee(menuMaskAnim, maskTarget, 0.01f);

        boolean renderMain = !hudPanelActive;
        if (activeThemeEditor != null && !settingsPanel.isActive()) {
            activeThemeEditor = null;
            themeEditorPreview.reset();
        }
        float distanceProgress = easeOutQuint(screenAnim);
        float fadeProgress = smootherStep(screenAnim);
        float previousAlpha = LayoutRender2D.setRenderAlphaMultiplier(fadeProgress);
        CombatantRenderSystem.ui().drawContext().colorOpacity(fadeProgress);
        try (RenderWarpStack.Scope ignored = pushLifecycleWarp(distanceProgress)) {
            if (renderMain) {
                renderPanelShadow(palette);

                backgroundComponent.render(shellX, shellY, shellW, shellH, prismProgress);
                renderShellChrome(palette);
                logo.render(shellX + 1f, shellY + 3f, 84f, 52f, mx, my, dt, isInteractive() && !settingsPanel.isActive());

                categoryContainer.render(categoryX, categoryY, mx, my, category);
                if (category != Category.CONFIGS || configProfilesComponent.usesGlobalSearch()) {
                    searchComponent.render(searchX, searchY, 160f, 30f);
                }

                if (categoryTransition < 1f) {
                    float millisDt = FastFps.frameTiming().visualDeltaSeconds(VisualSource.WALL);
                    categoryTransition = Math.min(1f, categoryTransition + (millisDt * 1000f) / CATEGORY_TRANSITION_DURATION_MS);
                }

                try (SettingsCardTransition.SectionScope ignoredTransition = SettingsCardTransition.push(categoryTransition)) {
                    if (category == Category.THEMES) {
                        themeComponent.render(menuX, menuY, menuW, menuH, mx, my);
                    } else if (category == Category.MAIN_SETTINGS) {
                        mainSettingsComponent.render(menuX, menuY, menuW, menuH, mx, my);
                    } else if (category == Category.RELATIONS) {
                        relationsComponent.render(menuX, menuY, menuW, menuH, mx, my);
                    } else if (category == Category.CONFIGS) {
                        configProfilesComponent.render(menuX, menuY, menuW, menuH, mx, my);
                    } else {
                        List<ModuleComponent.CardEntry> entries = visibleCardsForCategory();
                        moduleComponent.render(menuX, menuY, menuW, menuH, entries);
                    }
                }
            }

            if (renderMain && menuMaskAnim > 0.01f) {
                int c0 = LayoutRender2D.alpha(palette.menuMaskLeft(), menuMaskAnim * fadeProgress);
                int c1 = LayoutRender2D.alpha(palette.menuMaskRight(), menuMaskAnim * fadeProgress);
                LayoutRender2D.roundedQuad(shellX, shellY, shellW, shellH, 16f, c0, c1, c1, c0);
            }

            if (activeThemeEditor != null && settingsPanel.isActive()) {
                themeEditorPreview.render(activeThemeEditor, menuX, menuY, menuW, menuH, mx, my);
            }

            settingsPanel.render(menuX, menuY, menuW, menuH, mx, my);
            if (category == Category.CONFIGS && renderMain) {
                configProfilesComponent.renderDiff(shellX + shellW + 24f, shellY + 8f,
                        410f, shellH - 16f);
            }
        } finally {
            CombatantRenderSystem.ui().drawContext().colorOpacity(1.0f);
            LayoutRender2D.restoreRenderAlphaMultiplier(previousAlpha);
        }

        if (renderMain && !settingsPanel.isActive()) {
            renderContextHints(areaX, areaY, areaW, areaH, fadeProgress);
        }
    }

    private void renderContextHints(float areaX, float areaY, float areaW, float areaH, float alpha) {
        MainConfig config = MainConfig.get();
        if (!config.isClickGuiModulesHintsEnabled()) return;

        String primary;
        String secondary;
        String tertiary;
        switch (category) {
            case HUD -> {
                primary = ClickGuiI18n.tr("clickgui.hints.settings.hud.toggle", "LMB - toggle HUD element");
                secondary = ClickGuiI18n.tr("clickgui.hints.settings.hud.settings", "RMB - open element settings");
                tertiary = ClickGuiI18n.tr("clickgui.hints.settings.hud.drag", "Open settings - edit widget position");
            }
            case UI -> {
                primary = ClickGuiI18n.tr("clickgui.hints.settings.ui.toggle", "LMB - toggle UI element");
                secondary = ClickGuiI18n.tr("clickgui.hints.settings.ui.settings", "RMB - open element settings");
                tertiary = ClickGuiI18n.tr("clickgui.hints.settings.ui.search", "Ctrl+F - search cards");
            }
            case THEMES -> {
                primary = ClickGuiI18n.tr("clickgui.hints.settings.themes.select", "LMB - select theme");
                secondary = ClickGuiI18n.tr("clickgui.hints.settings.themes.edit", "Edit - open theme editor");
                tertiary = ClickGuiI18n.tr("clickgui.hints.settings.themes.scroll", "Wheel - scroll themes");
            }
            case MAIN_SETTINGS -> {
                primary = ClickGuiI18n.tr("clickgui.hints.settings.main.select", "LMB - change setting");
                secondary = ClickGuiI18n.tr("clickgui.hints.settings.main.category", "Left list - switch setting group");
                tertiary = ClickGuiI18n.tr("clickgui.hints.settings.main.scroll", "Wheel - scroll settings");
            }
            case RELATIONS -> {
                primary = ClickGuiI18n.tr("clickgui.hints.settings.relations.mode", "Top pills - choose relation list");
                secondary = ClickGuiI18n.tr("clickgui.hints.settings.relations.add", "Saved/Online - switch player source");
                tertiary = ClickGuiI18n.tr("clickgui.hints.settings.relations.search", "Search - filter names");
            }
            case CONFIGS -> {
                primary = ClickGuiI18n.tr("clickgui.hints.settings.configs.select", "LMB - select config");
                secondary = ClickGuiI18n.tr("clickgui.hints.settings.configs.rename", "Click name - rename config");
                tertiary = ClickGuiI18n.tr("clickgui.hints.settings.configs.enter", "Enter/Esc - confirm or cancel text edit");
            }
            default -> {
                primary = ClickGuiI18n.tr("clickgui.hints.settings.generic.select", "LMB - select");
                secondary = ClickGuiI18n.tr("clickgui.hints.settings.generic.scroll", "Wheel - scroll");
                tertiary = ClickGuiI18n.tr("clickgui.hints.settings.generic.search", "Ctrl+F - search");
            }
        }

        ClickGuiHintOverlay.renderBottomLeft(
                areaX,
                areaY,
                areaW,
                areaH,
                alpha,
                primary,
                secondary,
                tertiary,
                ClickGuiI18n.tr("clickgui.hints.settings.close", "Esc - close ClickGUI"),
                ClickGuiI18n.tr("clickgui.hints.settings.hide", "Alt+H - hide hints")
        );
    }

    private static boolean isHintToggle(int keyCode, int modifiers) {
        return keyCode == combatant.client.input.InputKeys.H && (modifiers & combatant.client.input.InputModifierMask.ALT) != 0;
    }

    /** HUD drag may start on the free backdrop, never on Settings chrome or its panel. */
    public boolean allowsHudPreviewPointer(float mx, float my) {
        return isInteractive() && settingsPanel.blocksMenuInput()
                && !settingsPanel.containsPointer(mx, my)
                && !(mx >= shellX && mx <= shellX + shellW
                && my >= shellY && my <= shellY + shellH);
    }

    public boolean mouseClicked(float mx, float my, int button) {
        if (!isInteractive()) return false;
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT && button != combatant.client.input.InputKeys.MOUSE_RIGHT) return false;

        if (activeThemeEditor != null && themeEditorPreview.mouseClicked(activeThemeEditor, mx, my, button)) {
            // Preview switches are local to the specimen; editing continues.
            return true;
        }

        if (settingsPanel.mouseClicked(mx, my, button)) {
            if (ClickGuiSearch.isActive()) ClickGuiSearch.unfocus();
            return true;
        }
        if (settingsPanel.blocksMenuInput()) {
            // An open HUD settings panel owns its controls, but the free canvas
            // outside the menu shell belongs to the draggable HUD editor.
            return !DraggableHudElementRegistry.isForceVisible()
                    || (mx >= shellX && mx <= shellX + shellW
                    && my >= shellY && my <= shellY + shellH);
        }

        if (button == combatant.client.input.InputKeys.MOUSE_LEFT
                && mx >= shellX + 1f && mx <= shellX + 85f && my >= shellY + 3f && my <= shellY + 55f) {
            logo.animation().skipIntro();
            logo.animation().activate();
            return true;
        }

        if (category == Category.CONFIGS) configProfilesComponent.pointerFocus(mx, my);
        if ((category != Category.CONFIGS || configProfilesComponent.usesGlobalSearch())
                && searchComponent.click(searchX, searchY, 160f, 30f, mx, my, button)) {
            return true;
        }

        Category hitCategory = categoryContainer.click(categoryX, categoryY, mx, my);
        if (hitCategory != null) {
            if (hitCategory != category) {
                if (category == Category.CONFIGS) configProfilesComponent.unfocus();
                category = hitCategory;
                cardsDirty = true;
                categoryTransition = 0f;
                GuiSound.CHANGE_MODE.feedback(0.70);
                moduleComponent.resetScroll();
                themeComponent.resetScroll();
                mainSettingsComponent.resetScroll();
                relationsComponent.resetScroll();
                configProfilesComponent.resetScroll();
            }
            return true;
        }

        if (category == Category.THEMES) {
            if (themeComponent.mousePressedScrollbar(mx, my, button)) return true;
            ThemeComponent.ThemeAction action = themeComponent.click(mx, my, button);
            if (action == null) return false;
            if (action.type() == ThemeComponent.ThemeActionType.SELECT && action.themeId() != null) {
                Theme.setTheme(action.themeId(), mx, my);
                GuiSound.CHANGE_MODE.feedback(0.70);
            } else if (action.type() == ThemeComponent.ThemeActionType.ADD) {
                openThemeEditor(EditableClickGuiTheme.createFromCurrent());
                GuiSound.BUTTON.feedback(0.70);
            } else if (action.type() == ThemeComponent.ThemeActionType.EDIT && action.themeId() != null) {
                openThemeEditor(EditableClickGuiTheme.existing(action.themeId()));
                GuiSound.BUTTON.feedback(0.70);
            } else if (action.type() == ThemeComponent.ThemeActionType.DELETE && action.themeId() != null) {
                Theme.deleteCustomTheme(action.themeId());
                GuiSound.BUTTON.feedback(0.65);
            }
            return true;
        }

        if (category == Category.CONFIGS) {
            if (configProfilesComponent.mousePressedScrollbar(mx, my, button)) return true;
            return configProfilesComponent.click(mx, my, button);
        }

        if (category == Category.MAIN_SETTINGS) {
            if (mainSettingsComponent.mousePressedScrollbar(mx, my, button)) return true;
            return mainSettingsComponent.mouseClicked(mx, my, button);
        }

        if (category == Category.RELATIONS) {
            if (relationsComponent.mousePressedScrollbar(mx, my, button)) return true;
            return relationsComponent.click(mx, my, button);
        }

        if (moduleComponent.mousePressedScrollbar(mx, my, button)) return true;
        ModuleComponent.CardAction action = moduleComponent.click(mx, my, button);
        if (action == null) return false;
        if (action.toggleable() && (action.statusClick() || action.leftClick())) {
            toggleEntry(action.getId());
        }
        if (action.rightClick()) {
            openSettings(action.getId());
        }
        return true;
    }

    public void mouseReleased(float mx, float my, int button) {
        if (!isInteractive()) return;
        if (button == combatant.client.input.InputKeys.MOUSE_LEFT) combatant.client.util.text.SingleLineTextInput.mouseReleased();
        settingsPanel.mouseReleased(mx, my, button);
        themeComponent.mouseReleased(button);
        mainSettingsComponent.mouseReleased(mx, my, button);
        relationsComponent.mouseReleased(button);
        configProfilesComponent.mouseReleased(mx, my, button);
        moduleComponent.mouseReleased(button);
    }

    public void mouseScrolled(float mx, float my, double delta) {
        if (!isInteractive()) return;
        if (settingsPanel.mouseScrolled(mx, my, delta)) return;
        if (settingsPanel.blocksMenuInput()) return;
        if (category == Category.THEMES) {
            themeComponent.scroll(mx, my, menuX, menuY, menuW, menuH, delta);
        } else if (category == Category.MAIN_SETTINGS) {
            mainSettingsComponent.scroll(mx, my, delta);
        } else if (category == Category.RELATIONS) {
            relationsComponent.scroll(mx, my, delta);
        } else if (category == Category.CONFIGS) {
            configProfilesComponent.scroll(mx, my, menuX, menuY, menuW, menuH, delta);
        } else {
            moduleComponent.scroll(mx, my, menuX, menuY, menuW, menuH, delta);
        }
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!isInteractive()) return false;

        if (settingsPanel.isActive() && settingsPanel.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }

        if (isHintToggle(keyCode, modifiers)) {
            MainConfig config = MainConfig.get();
            config.setClickGuiModulesHintsEnabled(!config.isClickGuiModulesHintsEnabled());
            return true;
        }

        if (category == Category.MAIN_SETTINGS && mainSettingsComponent.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }

        if (category == Category.CONFIGS && configProfilesComponent.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }

        if (category == Category.RELATIONS && relationsComponent.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }

        boolean shortcut = (modifiers & combatant.client.input.InputModifierMask.SHORTCUT) != 0;

        if (shortcut && scanCode == 'f') {
            ClickGuiSearch.focus();
            return true;
        }

        if (ClickGuiSearch.isActive()) {
            if (keyCode == combatant.client.input.InputKeys.ESCAPE) {
                if (ClickGuiSearch.hasQuery()) {
                    ClickGuiSearch.unfocus();
                } else {
                    ClickGuiSearch.deactivate();
                }
                return true;
            }

            ClickGuiSearch.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }

        if (!shortcut && !settingsPanel.isActive() && keyCode == combatant.client.input.InputKeys.SLASH
                && (category != Category.CONFIGS || configProfilesComponent.usesGlobalSearch())) {
            ClickGuiSearch.focus();
            suppressNextSlashChar = true;
            return true;
        }

        if (keyCode == combatant.client.input.InputKeys.ESCAPE && ClickGuiSearch.hasQuery()) {
            ClickGuiSearch.deactivate();
            return true;
        }

        return false;
    }

    public boolean charTyped(char chr, int modifiers) {
        if (!isInteractive()) return false;
        if (suppressNextSlashChar && chr == '/') {
            suppressNextSlashChar = false;
            return true;
        }
        suppressNextSlashChar = false;
        if (category == Category.MAIN_SETTINGS && mainSettingsComponent.charTyped(chr, modifiers)) {
            return true;
        }

        if (category == Category.CONFIGS && configProfilesComponent.charTyped(chr, modifiers)) {
            return true;
        }

        if (category == Category.RELATIONS && relationsComponent.charTyped(chr, modifiers)) {
            return true;
        }

        if (settingsPanel.charTyped(chr, modifiers)) return true;

        if (ClickGuiSearch.isActive()) {
            ClickGuiSearch.append(chr);
            return true;
        }
        return false;
    }

    public boolean onFilesDrop(List<Path> paths) {
        if (!isInteractive() || category != Category.CONFIGS) return false;
        return configProfilesComponent.importDroppedFiles(paths);
    }

    private void layout(float areaX, float areaY, float areaW, float areaH) {
        boolean diff = category == Category.CONFIGS && configProfilesComponent.isDiffActive();
        float auxiliaryWidth = diff ? 434f : 0f;
        menuW = MENU_W;
        menuH = MENU_H;
        float groupWidth = MENU_W + 80f + auxiliaryWidth;
        float centeredShellX = areaX + (areaW - (MENU_W + 80f)) * 0.5f;
        float groupX = Math.max(areaX, Math.min(centeredShellX, areaX + areaW - groupWidth));
        menuX = groupX + 40f;
        menuY = areaY + (areaH - menuH) * 0.5f;

        shellX = menuX - 40f;
        shellY = menuY;
        shellW = menuW + 80f;
        shellH = menuH;

        categoryX = menuX - 40f;
        categoryY = menuY + 80f;
        searchX = menuX + 660f;
        searchY = menuY + 15f;
    }

    private boolean isInteractive() {
        return openTarget && screenAnim >= INPUT_READY_PROGRESS;
    }

    private RenderWarpStack.Scope pushLifecycleWarp(float progress) {
        // Opening/closing is alpha-only now. Perspective scale during the lifecycle
        // made text and clip boundaries drift for a few frames and added more motion
        // than the Settings surface needs.
        return RenderWarpStack.push(null);
    }

    private void renderShellChrome(SettingsGuiPalette palette) {
        float hLineY = shellY + 56f;
        float lineThickness = 1f;
        float hLineW = shellW - 86f;

        LayoutRender2D.rectQuad(
                shellX + 86f, hLineY, hLineW, lineThickness,
                palette.menuLineStrong(),
                palette.menuLineLow(),
                palette.menuLineStrong(),
                palette.menuLineLow()
        );

        if (category.iconToken()) {
            TextRenderer icons = BuiltinFontCatalog.ICONS.renderer(BuiltinFontCatalog.ONEST_REGULAR.renderer());
            float iconSize = 23f;
            float textSize = 23f;
            float baseX = shellX + 100f;
            float baseY = shellY + 27f;
            LayoutRender2D.drawText(
                    icons,
                    category.token(),
                    baseX,
                    baseY,
                    iconSize,
                    palette.menuHeaderText(),
                    false
            );
            float iconW = LayoutRender2D.textWidth(icons, category.token(), iconSize);
            LayoutRender2D.drawText(
                    BuiltinFontCatalog.ONEST_REGULAR.renderer(),
                    " " + category.title(),
                    baseX + iconW + 3f,
                    baseY,
                    textSize,
                    palette.menuHeaderText(),
                    false
            );
        } else if (category.svgIcon()) {
            float iconSize = 23f;
            float textSize = 23f;
            float baseX = shellX + 100f;
            float baseY = shellY + 27f;
            CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(
                    category.token(),
                    baseX,
                    baseY + 1f,
                    iconSize,
                    iconSize,
                    SvgRenderOptions.overrideColor(palette.menuHeaderText())
            ));
            LayoutRender2D.drawText(
                    BuiltinFontCatalog.ONEST_REGULAR.renderer(),
                    " " + category.title(),
                    baseX + iconSize + 3f,
                    baseY,
                    textSize,
                    palette.menuHeaderText(),
                    false
            );
        } else {
            LayoutRender2D.drawText(
                    BuiltinFontCatalog.ONEST_REGULAR.renderer(),
                    "| " + category.title(),
                    shellX + 100f,
                    shellY + 27f,
                    23f,
                    palette.menuHeaderText(),
                    false
            );
        }
    }

    private void renderPanelShadow(SettingsGuiPalette palette) {
        LayoutRender2D.roundedSoftShadow(
                shellX,
                shellY,
                shellW,
                shellH,
                16f,
                16f,
                0.018f,
                palette.menuShadow()
        );
    }

    private void toggleEntry(String id) {
        MenuSettingsResolver.toggleEntry(id);
        cardsDirty = true;
    }

    private void openSettings(String id) {
        MenuSettingsResolver.ResolvedSettings resolved = MenuSettingsResolver.resolveSettings(id);
        if (resolved == null || resolved.settings().isEmpty()) return;
        settingsPanel.open(resolved.getId(), resolved.title(), resolved.settings(), resolved.hudContext());
    }

    private void openThemeEditor(EditableClickGuiTheme editor) {
        if (editor == null) return;
        activeThemeEditor = editor;
        themeEditorPreview.reset();
        settingsPanel.openEditor("theme:" + editor.id(), editor.title(), editor.buildSettings());
    }

    public enum Category {
        HUD("HUD", "clickgui.settings.tab.hud", "HUD", IconKind.TEXT),
        UI("UI", "clickgui.settings.tab.ui", "UI", IconKind.TEXT),
        THEMES("G", "clickgui.settings.tab.themes", "Themes", IconKind.FONT),
        MAIN_SETTINGS("columns-3-cog", "clickgui.settings.tab.main_settings", "Main Settings", IconKind.SVG),
        RELATIONS("user-pen", "clickgui.settings.tab.relations", "Relations", IconKind.SVG),
        CONFIGS("folder-cog", "clickgui.settings.tab.configs", "Configs", IconKind.SVG);

        private final String token;
        private final String titleKey;
        private final String fallbackTitle;
        private final IconKind iconKind;

        Category(String token, String titleKey, String fallbackTitle, IconKind iconKind) {
            this.token = token;
            this.titleKey = titleKey;
            this.fallbackTitle = fallbackTitle;
            this.iconKind = iconKind;
        }

        public String token() {
            return token;
        }

        public String title() {
            return ClickGuiI18n.tr(titleKey, fallbackTitle);
        }

        public boolean iconToken() {
            return iconKind == IconKind.FONT;
        }

        public boolean svgIcon() {
            return iconKind == IconKind.SVG;
        }

        public enum IconKind {
            TEXT,
            FONT,
            SVG
        }
    }
}
