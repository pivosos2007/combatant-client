/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings;


import combatant.client.features.theme.Theme;
import combatant.client.features.theme.Themes;

// TODO: Adapt existing theme-derived colors, fonts and metrics into shared Combatant design tokens and scoped style variants. Remove duplicate constants after consumers migrate.
public final class SettingsGuiPalette {
    private final Themes.Theme theme;
    private final float legacyWeight;

    private SettingsGuiPalette(Themes.Theme theme) {
        this.theme = theme;
        this.legacyWeight = Theme.legacyWeight();
    }

    public static SettingsGuiPalette current() {
        return new SettingsGuiPalette(Theme.theme());
    }

    public static SettingsGuiPalette at(float x, float y) {
        try (var ignored = Theme.at(x, y)) { return current(); }
    }

    private int withLegacy(int normal, int legacy) { return mix(normal, legacy, legacyWeight); }

    public static int withAlpha(int color, int alpha) {
        int a = clamp(alpha);
        return (color & 0x00FFFFFF) | ((a & 0xFF) << 24);
    }

    public static int mix(int from, int to, float t) {
        t = clamp01(t);
        int a = Math.round(((from >>> 24) & 0xFF) * (1f - t) + ((to >>> 24) & 0xFF) * t);
        int r = Math.round(((from >>> 16) & 0xFF) * (1f - t) + ((to >>> 16) & 0xFF) * t);
        int g = Math.round(((from >>> 8) & 0xFF) * (1f - t) + ((to >>> 8) & 0xFF) * t);
        int b = Math.round((from & 0xFF) * (1f - t) + (to & 0xFF) * t);
        return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    public static int darken(int color, float t) {
        return mix(color, 0xFF000000, t);
    }

    private static float clamp01(float v) {
        if (v < 0f) return 0f;
        return Math.min(v, 1f);
    }

    private static int clamp(int v) {
        if (v < 0) return 0;
        return Math.min(v, 255);
    }

    public int menuMaskLeft() {
        return withLegacy(withAlpha(darken(theme.windowBg(), 0.82f), 245), 0xF5030406);
    }

    public int menuMaskRight() {
        return withLegacy(withAlpha(darken(theme.windowBg(), 0.76f), 245), 0xF5050609);
    }

    public int menuWindowBgLeft() {
        return withLegacy(withAlpha(mix(theme.windowBg(), theme.surface(), 0.18f), 205), 0xCD121314);
    }

    public int menuWindowBgRight() {
        return withLegacy(withAlpha(darken(mix(theme.windowBg(), theme.windowHeader(), 0.30f), 0.18f), 205), 0xCD000205);
    }

    public int menuWindowStroke() {
        return withLegacy(withAlpha(mix(theme.windowStroke(), theme.surface(), 0.25f), 225), 0xE1121314);
    }

    public int workspaceGlassTint() {
        return mix(theme.windowBg(), theme.surface(), 0.28f);
    }

    public int workspaceWashLeft() {
        return withLegacy(withAlpha(mix(theme.windowBg(), theme.surface(), 0.22f), 104), 0x68141619);
    }

    public int workspaceWashRight() {
        return withLegacy(withAlpha(darken(mix(theme.windowBg(), theme.windowHeader(), 0.32f), 0.10f), 116), 0x74101217);
    }

    public int glassEdgeStrong() {
        return withLegacy(withAlpha(mix(theme.textMuted(), theme.strokeSoft(), 0.52f), 117), 0x75969CAA);
    }

    public int glassEdgeSoft() {
        return withLegacy(withAlpha(mix(theme.windowStroke(), theme.strokeSoft(), 0.42f), 52), 0x342F343D);
    }

    public int navigationPlaneTop() {
        return withLegacy(withAlpha(darken(mix(theme.windowBg(), theme.surface(), 0.18f), 0.22f), 178), 0xB20B0D11);
    }

    public int navigationPlaneBottom() {
        return withLegacy(withAlpha(darken(mix(theme.windowBg(), theme.windowHeader(), 0.20f), 0.32f), 196), 0xC407090D);
    }

    public int contentPlaneTop() {
        return withLegacy(withAlpha(mix(theme.windowBg(), theme.surface(), 0.26f), 130), 0x8217191D);
    }

    public int contentPlaneBottom() {
        return withLegacy(withAlpha(darken(mix(theme.windowBg(), theme.surface(), 0.18f), 0.17f), 150), 0x96101216);
    }

    public int controlSurface() {
        return withLegacy(withAlpha(mix(theme.surface(), theme.windowHeader(), 0.24f), 122), 0x7A202329);
    }

    public int controlSurfaceHover() {
        return withLegacy(withAlpha(mix(theme.surfaceHover(), theme.accentSoft(), 0.10f), 160), 0xA02A2E36);
    }

    public int menuLineLow() {
        return withLegacy(withAlpha(mix(theme.strokeSoft(), theme.windowStroke(), 0.55f), 15), 0x0F373746);
    }

    public int menuLineMid() {
        return withLegacy(withAlpha(mix(theme.strokeSoft(), theme.windowStroke(), 0.55f), 50), 0x32373746);
    }

    public int menuLineStrong() {
        return withLegacy(withAlpha(mix(theme.strokeSoft(), theme.windowStroke(), 0.55f), 250), 0xFA373746);
    }

    public int menuSweepStart() {
        return withLegacy(withAlpha(mix(theme.textMuted(), theme.strokeSoft(), 0.35f), 35), 0x235C6276);
    }

    public int menuSweepEnd() {
        return withLegacy(withAlpha(mix(theme.textPrimary(), theme.strokeSoft(), 0.28f), 140), 0x8C767C94);
    }

    public int menuHeaderText() {
        return withLegacy(withAlpha(theme.textPrimary(), 245), 0xFFF5F5FF);
    }

    public int menuCategoryHoverLeft() {
        return withLegacy(withAlpha(mix(theme.surface(), theme.strokeSoft(), 0.32f), 100), 0x64373737);
    }

    public int menuCategoryHoverRight() {
        return withLegacy(withAlpha(mix(theme.surfaceHover(), theme.accentSoft(), 0.12f), 100), 0x64555564);
    }

    public int menuCategorySelectedLeft() {
        return withLegacy(withAlpha(mix(theme.surface(), theme.windowHeader(), 0.34f), 135), 0x87151515);
    }

    public int menuCategorySelectedRight() {
        return withLegacy(withAlpha(mix(theme.surfaceHover(), theme.strokeSoft(), 0.22f), 135), 0x873D3D3D);
    }

    public int menuCategoryText() {
        return withLegacy(withAlpha(theme.textPrimary(), 224), 0xE0FFFFFF);
    }

    public int menuShadow() {
        return withLegacy(withAlpha(0xFF000000, 95), 0x5F000000);
    }

    public int panelBgLeft() {
        return withLegacy(withAlpha(mix(theme.windowBg(), theme.surface(), 0.30f), 175), 0xAF121314);
    }

    public int panelBgRight() {
        return withLegacy(withAlpha(darken(mix(theme.windowBg(), theme.windowHeader(), 0.42f), 0.25f), 175), 0xAF000205);
    }

    public int panelStroke() {
        return withLegacy(withAlpha(mix(theme.windowStroke(), theme.strokeSoft(), 0.40f), 225), 0xE1121314);
    }

    public int panelDivider() {
        return withLegacy(withAlpha(mix(theme.strokeSoft(), theme.windowStroke(), 0.50f), 255), 0xFF303030);
    }

    public int panelText() {
        return withLegacy(withAlpha(theme.textPrimary(), 245), 0xF5F5F5FF);
    }

    public int panelMuted() {
        return withLegacy(withAlpha(mix(theme.textMuted(), theme.textPrimary(), 0.12f), 160), 0xA0A5A5A5);
    }

    public int panelShadow() {
        return withLegacy(withAlpha(0xFF000000, 95), 0x5F000000);
    }

    public int panelBlurTint() {
        return withLegacy(darken(theme.windowBg(), 0.70f), 0xFF000000);
    }

    public int panelPillBase() {
        return withLegacy(withAlpha(mix(theme.surface(), theme.windowHeader(), 0.45f), 75), 0x4B1F1B23);
    }

    public int panelPillActive() {
        return withLegacy(withAlpha(mix(theme.surfaceHover(), theme.accentSoft(), 0.28f), 255), 0xFF414141);
    }

    public int panelScrollTrackA() {
        return withLegacy(withAlpha(mix(theme.surface(), theme.windowBg(), 0.35f), 75), 0x4B232323);
    }

    public int panelScrollTrackB() {
        return withLegacy(withAlpha(mix(theme.surfaceHover(), theme.windowBg(), 0.35f), 95), 0x5F2D2D2D);
    }

    public int panelScrollHandleA() {
        return withLegacy(withAlpha(mix(theme.strokeSoft(), theme.surfaceHover(), 0.20f), 75), 0x4B2C2C2C);
    }

    public int panelScrollHandleB() {
        return withLegacy(withAlpha(mix(theme.accentSoft(), theme.strokeSoft(), 0.45f), 95), 0x5F656565);
    }

    public int moduleCardTop() {
        return withLegacy(withAlpha(mix(theme.surface(), theme.windowHeader(), 0.30f), 145), 0x91171819);
    }

    public int moduleCardTopStrong() {
        return withLegacy(withAlpha(mix(theme.surface(), theme.surfaceHover(), 0.52f), 255), 0xFF131315);
    }

    public int moduleCardBottom() {
        return withLegacy(withAlpha(darken(mix(theme.windowBg(), theme.surface(), 0.20f), 0.40f), 145), 0x910A0C0F);
    }

    public int moduleCardBottomStrong() {
        return withLegacy(withAlpha(mix(theme.surface(), theme.windowHeader(), 0.46f), 255), 0xFF131315);
    }

    public int moduleDividerStart() {
        return withLegacy(withAlpha(mix(theme.windowStroke(), theme.strokeSoft(), 0.35f), 185), 0xB9191928);
    }

    public int moduleDividerEnd() {
        return withLegacy(withAlpha(mix(theme.strokeSoft(), theme.accentSoft(), 0.22f), 185), 0xB937373C);
    }

    public int moduleTitleText() {
        return withLegacy(withAlpha(theme.textPrimary(), 255), 0xFFFFFFFF);
    }

    public int moduleDescriptionText() {
        return withLegacy(withAlpha(theme.textMuted(), 186), 0xBA808080);
    }

    public int moduleDescriptionIcon() {
        return withLegacy(withAlpha(mix(theme.textMuted(), theme.textPrimary(), 0.10f), 170), 0xAA808080);
    }

    public int moduleBindBg0() {
        return withLegacy(withAlpha(mix(theme.surface(), theme.windowHeader(), 0.20f), 80), 0x503D4347);
    }

    public int moduleBindBg1() {
        return withLegacy(withAlpha(mix(theme.surfaceHover(), theme.windowHeader(), 0.22f), 80), 0x50474D51);
    }

    public int moduleBindBg2() {
        return withLegacy(withAlpha(mix(theme.surfaceHover(), theme.accentSoft(), 0.12f), 80), 0x5051575B);
    }

    public int moduleBindBg3() {
        return withLegacy(withAlpha(mix(theme.surface(), theme.accentSoft(), 0.18f), 80), 0x505B6165);
    }

    public int moduleBindStroke() {
        return withLegacy(withAlpha(mix(theme.strokeSoft(), theme.textMuted(), 0.42f), 255), 0xFF9B9BA5);
    }

    public int moduleBindText() {
        return withLegacy(withAlpha(mix(theme.textMuted(), theme.textPrimary(), 0.28f), 255), 0xFF878894);
    }

    public int moduleNoSettingsText() {
        return withLegacy(withAlpha(mix(theme.textMuted(), theme.textPrimary(), 0.15f), 150), 0x966E707A);
    }

    public int moduleScrollTrackA() {
        return panelScrollTrackA();
    }

    public int moduleScrollTrackB() {
        return panelScrollTrackB();
    }

    public int moduleScrollHandleA() {
        return panelScrollHandleA();
    }

    public int moduleScrollHandleB() {
        return panelScrollHandleB();
    }
}
