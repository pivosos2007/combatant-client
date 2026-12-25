/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.theme;

import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.ClickGuiSearch;
import combatant.client.features.gui.clickgui.layout.screen.settings.SettingsGuiPalette;
import combatant.client.features.gui.clickgui.layout.screen.settings.render.SettingsCardTransition;
import combatant.client.features.gui.clickgui.util.ClickGuiI18n;
import combatant.client.features.gui.clickgui.util.ClickGuiMath;
import combatant.client.features.theme.Theme;
import combatant.client.features.theme.Themes;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.helpers.ScissorFunction;
import combatant.client.render.helpers.SystemCursor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// TODO: Compose theme selection and editing with shared swatches, color picker, list/card and settings controls; preserve theme store, preview and save/restore semantics.
public final class ThemeComponent {
    private static final String ADD_CARD_LABEL = "\u0414\u043e\u0431\u0430\u0432\u0438\u0442\u044c \u0442\u0435\u043c\u0443";

    private final List<Hit> hits = new ArrayList<>();
    private final Map<String, Float> swatchHoverByKey = new HashMap<>();
    private final SpectrumThemeSwatchTooltip swatchTooltip = new SpectrumThemeSwatchTooltip();
    private SpectrumThemeSwatchTooltip.Anchor hoveredSwatch;
    private float viewportX;
    private float viewportY;
    private float viewportW;
    private float viewportH;
    private final Map<String, Float> selectedAnimByTheme = new HashMap<>();
    private final Set<String> liveThemeIds = new HashSet<>();
    private float scroll;
    private float smoothedScroll;
    private boolean scrollbarVisible;
    private boolean draggingScrollbar;
    private float scrollbarX;
    private float scrollbarY;
    private float scrollbarW;
    private float scrollbarH;
    private float scrollbarThumbY;
    private float scrollbarThumbH;
    private float scrollbarMaxScroll;
    private float scrollbarDragOffset;

    private static void drawThemeGradientRect(float x, float y, float w, float h, float radius,
                                              Themes.GradientSpec gradient, int solidFallback) {
        // The specimens emphasize RGB so even low-alpha surfaces are legible on a small tile.
        // The tooltip reports the unmodified ARGB values, including their real alpha.
        if (gradient != null && gradient.enabled()) {
            LayoutRender2D.drawRoundedRectGradient(x, y, w, h, radius,
                    opaque(gradient.start()), opaque(gradient.end()), gradient.angleDeg());
        } else {
            LayoutRender2D.rounded(x, y, w, h, radius, opaque(solidFallback));
        }
    }

    private static int opaque(int color) {
        return color | 0xFF000000;
    }

    private static Themes.GradientSpec gradientFor(Themes.ThemeEntry entry, int slot) {
        return switch (slot) {
            case 0 -> entry.windowGradient();
            case 1 -> entry.headerGradient();
            case 2 -> entry.surfaceGradient();
            case 3 -> entry.cardGradient();
            default -> throw new IllegalArgumentException("Unknown theme swatch slot: " + slot);
        };
    }

    private static int fallbackFor(Themes.Theme theme, int slot) {
        return switch (slot) {
            case 0 -> theme.windowBg();
            case 1 -> theme.windowHeader();
            case 2 -> theme.surface();
            case 3 -> theme.cardEnabled();
            default -> throw new IllegalArgumentException("Unknown theme swatch slot: " + slot);
        };
    }

    private static String[] swatchLabels() {
        return new String[]{
                ClickGuiI18n.tr("clickgui.themes.swatch.window", "Window"),
                ClickGuiI18n.tr("clickgui.themes.swatch.header", "Header"),
                ClickGuiI18n.tr("clickgui.themes.swatch.surface", "Surface"),
                ClickGuiI18n.tr("clickgui.themes.swatch.card", "Card")
        };
    }

    private static List<Themes.ThemeEntry> filteredEntries() {
        List<Themes.ThemeEntry> all = Theme.themes();
        if (!ClickGuiSearch.hasQuery()) return all;
        List<Themes.ThemeEntry> out = new ArrayList<>();
        for (Themes.ThemeEntry entry : all) {
            if (ClickGuiSearch.matches(entry.name()) || ClickGuiSearch.matches(entry.getId())) {
                out.add(entry);
            }
        }
        return out;
    }

    private static boolean shouldShowAddCard() {
        if (!ClickGuiSearch.hasQuery()) return true;
        return ClickGuiSearch.matches(ADD_CARD_LABEL);
    }

    public void resetScroll() {
        scroll = 0f;
        smoothedScroll = 0f;
        draggingScrollbar = false;
        swatchHoverByKey.clear();
        swatchTooltip.reset();
    }

    public void scroll(float mx, float my, float menuX, float menuY, float menuW, float menuH, double amount) {
        float x = menuX + 62f;
        float y = menuY + 66f;
        float w = menuW - 84f;
        float h = menuH - 78f;
        if (!ClickGuiMath.insideRect(mx, my, x, y, w, h)) return;
        scroll += (float) (amount * 22f);
    }

    public boolean mousePressedScrollbar(float mx, float my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return false;
        if (!isScrollbarHovered(mx, my)) return false;
        draggingScrollbar = true;
        scrollbarDragOffset = ClickGuiMath.insideRect(mx, my, scrollbarX, scrollbarThumbY, scrollbarW, scrollbarThumbH)
                ? my - scrollbarThumbY
                : scrollbarThumbH * 0.5f;
        scrollToMouse(my);
        return true;
    }

    public void mouseReleased(int button) {
        if (button == combatant.client.input.InputKeys.MOUSE_LEFT) {
            draggingScrollbar = false;
        }
    }

    public ThemeAction click(float mx, float my, int button) {
        if (isScrollbarHovered(mx, my)) return null;
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT && button != combatant.client.input.InputKeys.MOUSE_RIGHT) return null;
        for (Hit hit : hits) {
            if (!ClickGuiMath.insideRect(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) continue;
            if (hit.deleteButton()) return button == combatant.client.input.InputKeys.MOUSE_LEFT && hit.custom() ? new ThemeAction(ThemeActionType.DELETE, hit.themeId()) : null;
            if (hit.addCard()) return button == combatant.client.input.InputKeys.MOUSE_LEFT ? new ThemeAction(ThemeActionType.ADD, null) : null;
            if (hit.themeId() == null || hit.themeId().isBlank()) return null;
            if (button == combatant.client.input.InputKeys.MOUSE_RIGHT && hit.custom()) return new ThemeAction(ThemeActionType.EDIT, hit.themeId());
            if (button == combatant.client.input.InputKeys.MOUSE_LEFT) return new ThemeAction(ThemeActionType.SELECT, hit.themeId());
        }
        return null;
    }

    public void render(float menuX, float menuY, float menuW, float menuH, float mx, float my) {
        hits.clear();
        hoveredSwatch = null;

        SettingsGuiPalette palette = SettingsGuiPalette.current();
        updateSelectedAnimations(Theme.themes());
        List<Themes.ThemeEntry> entries = filteredEntries();
        boolean includeAddCard = shouldShowAddCard();
        int cardsTotal = entries.size() + (includeAddCard ? 1 : 0);
        if (cardsTotal <= 0) {
            swatchTooltip.reset();
            return;
        }

        float areaX = menuX + 62f;
        float areaY = menuY + 66f;
        float areaW = menuW - 84f;
        float areaH = menuH - 78f;
        viewportX = areaX;
        viewportY = areaY;
        viewportW = areaW;
        viewportH = areaH;
        String[] labels = swatchLabels();

        int columns = 2;
        float gap = 12f;
        float cardW = (areaW - gap * (columns - 1)) / columns;
        float cardH = 92f;
        float stepY = cardH + gap;

        int rows = (cardsTotal + columns - 1) / columns;
        float contentH = rows * stepY - gap;
        float maxScroll = Math.max(0f, contentH - areaH);
        updateScrollbarMetrics(menuX, menuY, menuH, areaH, contentH, maxScroll);
        if (draggingScrollbar) {
            scrollToMouse(my);
        }

        scroll = ClickGuiMath.clamp(scroll, -maxScroll, 0f);
        smoothedScroll = ScalarInterpolation.lerpClampedNativePrecision(smoothedScroll, scroll, draggingScrollbar ? 0.55f : 0.2f);
        smoothedScroll = ScalarInterpolation.snapWithinIeee(smoothedScroll, scroll, draggingScrollbar ? 0.01f : 0.05f);
        // The selection halo belongs to the card, but extends a few pixels beyond it.
        float glowClipPadding = 9f;
        boolean clipped = ScissorFunction.pushRaw(
                areaX - glowClipPadding,
                areaY - glowClipPadding,
                areaW + glowClipPadding * 2f,
                areaH + glowClipPadding * 2f
        );

        int idx = 0;
        for (Themes.ThemeEntry entry : entries) {
            int col = idx % columns;
            int row = idx / columns;
            float x = areaX + col * (cardW + gap);
            float y = areaY + row * stepY + smoothedScroll;
            if (y + cardH < areaY || y > areaY + areaH) {
                idx++;
                continue;
            }
            boolean custom = !entry.builtin();
            drawThemeCard(entry, x, y, cardW, cardH, mx, my, SettingsGuiPalette.at(x + cardW * 0.5f, y + cardH * 0.5f), selectedAnim(entry.getId()), labels);
            if (custom) {
                float deleteSize = deleteButtonSize();
                hits.add(new Hit(deleteButtonX(x, cardW), deleteButtonY(y), deleteSize, deleteSize, entry.getId(), false, true, true));
            }
            hits.add(new Hit(x, y, cardW, cardH, entry.getId(), false, custom, false));
            idx++;
        }

        if (includeAddCard) {
            int col = idx % columns;
            int row = idx / columns;
            float x = areaX + col * (cardW + gap);
            float y = areaY + row * stepY + smoothedScroll;
            if (!(y + cardH < areaY || y > areaY + areaH)) {
                drawAddCard(x, y, cardW, cardH, SettingsGuiPalette.at(x + cardW * 0.5f, y + cardH * 0.5f));
                hits.add(new Hit(x, y, cardW, cardH, null, true, false, false));
            }
        }
        if (clipped) ScissorFunction.pop();
        renderScrollbar(menuX, menuY, menuH, areaH, contentH, maxScroll, palette);
        // Draw after the list scissor: Spectrum-style tips can extend outside the row viewport.
        swatchTooltip.render(hoveredSwatch, menuX, menuY, menuW, menuH);
    }

    private void updateSelectedAnimations(List<Themes.ThemeEntry> entries) {
        String currentId = Theme.currentId();
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        liveThemeIds.clear();

        for (Themes.ThemeEntry entry : entries) {
            String id = entry.getId();
            liveThemeIds.add(id);
            float target = id.equals(currentId) ? 1f : 0f;
            float value = selectedAnimByTheme.getOrDefault(id, target);
            value = ScalarInterpolation.stepByRateIeee(value, target, dt, target > value ? 11.5f : 9.5f);
            value = ScalarInterpolation.snapWithinIeee(value, target, 0.002f);
            selectedAnimByTheme.put(id, value);
        }

        selectedAnimByTheme.keySet().removeIf(id -> !liveThemeIds.contains(id));
    }

    private float selectedAnim(String themeId) {
        return selectedAnimByTheme.getOrDefault(themeId, themeId.equals(Theme.currentId()) ? 1f : 0f);
    }

    private void drawThemeCard(Themes.ThemeEntry entry,
                               float x,
                               float y,
                               float w,
                               float h,
                               float mx,
                               float my,
                               SettingsGuiPalette palette,
                               float selectedAnim,
                               String[] labels) {
        Themes.Theme t = entry.theme();
        float selected = Easing.IN_OUT_CUBIC.applyClampedIeee(selectedAnim);
        int selectedAccent = SettingsGuiPalette.withAlpha(t.accent(), Math.round(82f * selected));
        int selectedAccentSoft = SettingsGuiPalette.withAlpha(t.accentSoft(), Math.round(48f * selected));

        try (var transition = SettingsCardTransition.beginCard()) {
        if (selected > 0.001f) {
            LayoutRender2D.roundedSoftShadow(
                    x - 0.9f,
                    y - 0.9f,
                    w + 1.8f,
                    h + 1.8f,
                    10.7f,
                    7.2f + 2.8f * selected,
                    0.020f * selected,
                    SettingsGuiPalette.withAlpha(t.accent(), Math.round(62f * selected))
            );
        }

        LayoutRender2D.roundedQuad(
                x,
                y,
                w,
                h,
                10f,
                palette.moduleCardTop(),
                palette.moduleCardTopStrong(),
                palette.moduleCardBottom(),
                palette.moduleCardBottomStrong()
        );
        if (selected > 0.001f) {
            LayoutRender2D.roundedQuad(
                    x,
                    y,
                    w,
                    h,
                    10f,
                    selectedAccent,
                    selectedAccentSoft,
                    SettingsGuiPalette.withAlpha(t.accentSoft(), Math.round(24f * selected)),
                    SettingsGuiPalette.withAlpha(t.accent(), Math.round(38f * selected))
            );
            LayoutRender2D.roundedStrokeQuad(
                    x,
                    y,
                    w,
                    h,
                    10f,
                    1.1f + 0.7f * selected,
                    SettingsGuiPalette.withAlpha(t.accent(), Math.round(235f * selected)),
                    SettingsGuiPalette.withAlpha(t.accentSoft(), Math.round(190f * selected)),
                    SettingsGuiPalette.withAlpha(t.accentSoft(), Math.round(115f * selected)),
                    SettingsGuiPalette.withAlpha(t.accent(), Math.round(180f * selected))
            );

        }
        float dividerInset = 10f;
        LayoutRender2D.rectQuad(
                x + dividerInset,
                y + 40f,
                w - dividerInset * 2f,
                1f,
                SettingsGuiPalette.mix(palette.moduleDividerStart(), SettingsGuiPalette.withAlpha(t.accent(), 210), selected * 0.78f),
                SettingsGuiPalette.mix(palette.moduleDividerEnd(), SettingsGuiPalette.withAlpha(t.accentSoft(), 190), selected * 0.72f),
                SettingsGuiPalette.mix(palette.moduleDividerEnd(), SettingsGuiPalette.withAlpha(t.accentSoft(), 145), selected * 0.58f),
                SettingsGuiPalette.mix(palette.moduleDividerStart(), SettingsGuiPalette.withAlpha(t.accent(), 175), selected * 0.68f)
        );

        boolean custom = !entry.builtin();
        float titleSize = 18.4f;
        float titleReserve = custom ? 80f : 24f;
        String title = LayoutRender2D.fitText(BuiltinFontCatalog.ONEST_MEDIUM.renderer(), entry.name(), titleSize, w - titleReserve);
        LayoutRender2D.drawText(
                BuiltinFontCatalog.ONEST_MEDIUM.renderer(),
                title,
                x + 12f,
                y + 7.6f,
                titleSize,
                SettingsGuiPalette.mix(0xFFFFFFFF, SettingsGuiPalette.withAlpha(t.accent(), 255), selected * 0.24f),
                false
        );
        if (custom) {
            float tw = LayoutRender2D.textWidth(BuiltinFontCatalog.ONEST_MEDIUM.renderer(), title, titleSize);
            float iconSize = 14f;
            float iconX = Math.min(x + w - 56f, x + 14f + tw + 6f);
            CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of("paintbrush", iconX, y + 10.6f, iconSize, iconSize, SvgRenderOptions.overrideColor(SettingsGuiPalette.withAlpha(t.accent(), 230))));
            drawCardDeleteButton(x, y, w, mx, my, palette);
        }

        final int swatchCount = 4;
        float inset = 14f;
        float availableW = w - inset * 2f;
        float gap = 10f;
        float swatchW = Math.min(36f, (availableW - gap * (swatchCount - 1)) / swatchCount);
        float swatchStartX = x + (w - swatchW * swatchCount - gap * (swatchCount - 1)) * 0.5f;
        float swatchY = y + 50.8f;
        float swatchH = 20.4f;
        float hoverBoost = 1.5f;
        boolean insideViewport = !draggingScrollbar && ClickGuiMath.insideRect(mx, my, viewportX, viewportY, viewportW, viewportH);

        for (int i = 0; i < swatchCount; i++) {
            float cx = swatchStartX + i * (swatchW + gap);
            Themes.GradientSpec spec = gradientFor(entry, i);
            int fallback = fallbackFor(t, i);
            boolean hovered = insideViewport && ClickGuiMath.insideRect(mx, my, cx, swatchY, swatchW, swatchH);

            String key = entry.getId() + "#" + i;
            float anim = swatchHoverByKey.getOrDefault(key, 0f);
            anim = ScalarInterpolation.lerpClampedNativePrecision(anim, hovered ? 1f : 0f, 0.20f);
            anim = ScalarInterpolation.snapWithinIeee(anim, hovered ? 1f : 0f, 0.01f);
            swatchHoverByKey.put(key, anim);

            float grow = hoverBoost * anim;
            drawThemeGradientRect(cx - grow * 0.5f, swatchY - grow * 0.5f,
                    swatchW + grow, swatchH + grow, 4.6f, spec, fallback);
            if (hovered) {
                hoveredSwatch = new SpectrumThemeSwatchTooltip.Anchor(
                        entry.getId(), i, labels[i], cx, swatchY, swatchW, swatchH, spec, fallback);
            }
        }
        }
    }

    private static float deleteButtonSize() {
        return 24f;
    }

    private static float deleteButtonX(float x, float w) {
        return x + w - 32f;
    }

    private static float deleteButtonY(float y) {
        return y + 4.4f;
    }

    private void drawCardDeleteButton(float x,
                                      float y,
                                      float w,
                                      float mx,
                                      float my,
                                      SettingsGuiPalette palette) {
        float size = deleteButtonSize();
        float bx = deleteButtonX(x, w);
        float by = deleteButtonY(y);
        boolean hover = ClickGuiMath.insideRect(mx, my, bx, by, size, size);
        int bg = hover
                ? SettingsGuiPalette.withAlpha(0xFFE5484D, 64)
                : SettingsGuiPalette.withAlpha(palette.moduleCardBottomStrong(), 90);
        int stroke = hover
                ? SettingsGuiPalette.withAlpha(0xFFFF6B6F, 160)
                : SettingsGuiPalette.withAlpha(palette.moduleDividerEnd(), 80);
        LayoutRender2D.roundedQuad(bx, by, size, size, 7f, bg, bg, bg, bg);
        LayoutRender2D.roundedStroke(bx, by, size, size, 7f, 0.9f, stroke);
        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(
                "trash-2",
                bx + 4.8f,
                by + 4.6f,
                14.4f,
                14.4f,
                SvgRenderOptions.overrideColor(SettingsGuiPalette.withAlpha(hover ? 0xFFFFC4C7 : 0xFFFFFFFF, hover ? 245 : 160))
        ));
    }

    private void drawAddCard(float x, float y, float w, float h, SettingsGuiPalette palette) {
        try (var transition = SettingsCardTransition.beginCard()) {
        LayoutRender2D.roundedQuad(
                x,
                y,
                w,
                h,
                10f,
                palette.moduleCardTop(),
                palette.moduleCardTopStrong(),
                palette.moduleCardBottom(),
                palette.moduleCardBottomStrong()
        );

        float plusSize = 22f;
        float plusW = LayoutRender2D.textWidth(BuiltinFontCatalog.ONEST_MEDIUM.renderer(), "+", plusSize);
        float plusH = LayoutRender2D.textHeight(BuiltinFontCatalog.ONEST_MEDIUM.renderer(), plusSize);
        LayoutRender2D.drawText(
                BuiltinFontCatalog.ONEST_MEDIUM.renderer(),
                "+",
                x + (w - plusW) * 0.5f,
                y + 11f,
                plusSize,
                palette.panelText(),
                false
        );

        float titleSize = 15.2f;
        String title = LayoutRender2D.fitText(BuiltinFontCatalog.ONEST_REGULAR.renderer(), ADD_CARD_LABEL, titleSize, w - 24f);
        float tw = LayoutRender2D.textWidth(BuiltinFontCatalog.ONEST_REGULAR.renderer(), title, titleSize);
        float ty = y + h - plusH - 20f;
        LayoutRender2D.drawText(
                BuiltinFontCatalog.ONEST_REGULAR.renderer(),
                title,
                x + (w - tw) * 0.5f,
                ty,
                titleSize,
                palette.moduleDescriptionText(),
                false
        );
        }
    }

    private void renderScrollbar(float menuX, float menuY, float menuH, float areaH, float contentH, float maxScroll, SettingsGuiPalette palette) {
        updateScrollbarMetrics(menuX, menuY, menuH, areaH, contentH, maxScroll);
        if (!scrollbarVisible) return;

        float mx = ClickGuiRenderer.getMouseX();
        float my = ClickGuiRenderer.getMouseY();
        boolean hover = isScrollbarHovered(mx, my);
        if (hover || draggingScrollbar) {
            SystemCursor.set(SystemCursor.CursorType.SCROLL);
        }

        LayoutRender2D.roundedQuad(
                scrollbarX, scrollbarY, scrollbarW, scrollbarH, 4f,
                palette.moduleScrollTrackA(),
                palette.moduleScrollTrackB(),
                palette.moduleScrollTrackB(),
                palette.moduleScrollTrackA()
        );
        LayoutRender2D.roundedQuad(
                scrollbarX, scrollbarThumbY, scrollbarW, scrollbarThumbH, 4f,
                palette.moduleScrollHandleA(),
                palette.moduleScrollHandleB(),
                palette.moduleScrollHandleB(),
                palette.moduleScrollHandleA()
        );
    }

    private void updateScrollbarMetrics(float menuX, float menuY, float menuH, float areaH, float contentH, float maxScroll) {
        scrollbarVisible = maxScroll > 0f && contentH > areaH + 0.5f;
        scrollbarMaxScroll = Math.max(0f, maxScroll);
        if (!scrollbarVisible) {
            draggingScrollbar = false;
            scrollbarX = scrollbarY = scrollbarW = scrollbarH = scrollbarThumbY = scrollbarThumbH = 0f;
            return;
        }

        scrollbarW = 8f;
        scrollbarX = menuX + 800f - 70f - scrollbarW + 100f;
        scrollbarY = menuY + 66f;
        scrollbarH = menuH - 116f;
        scrollbarThumbH = Math.max(40f, scrollbarH * (areaH / contentH));
        float ratio = scrollbarMaxScroll <= 0f ? 0f : (-smoothedScroll / scrollbarMaxScroll);
        scrollbarThumbY = scrollbarY + (scrollbarH - scrollbarThumbH) * ScalarInterpolation.clampIeee(ratio, 0f, 1f);
    }

    private boolean isScrollbarHovered(float mx, float my) {
        if (!scrollbarVisible) return false;
        float pad = 4f;
        return ClickGuiMath.insideRect(mx, my, scrollbarX - pad, scrollbarY - pad, scrollbarW + pad * 2f, scrollbarH + pad * 2f);
    }

    private void scrollToMouse(float my) {
        if (!scrollbarVisible || scrollbarMaxScroll <= 0f) return;
        float span = scrollbarH - scrollbarThumbH;
        if (span <= 0.5f) return;
        float thumbTop = ScalarInterpolation.clampIeee(my - scrollbarDragOffset, scrollbarY, scrollbarY + span);
        float ratio = (thumbTop - scrollbarY) / span;
        scroll = -scrollbarMaxScroll * ScalarInterpolation.clampIeee(ratio, 0f, 1f);
    }

    public enum ThemeActionType {
        SELECT,
        ADD,
        EDIT,
        DELETE
    }

    public record ThemeAction(ThemeActionType type, String themeId) {
    }

    private record Hit(float x, float y, float w, float h, String themeId, boolean addCard, boolean custom, boolean deleteButton) {
    }
}
