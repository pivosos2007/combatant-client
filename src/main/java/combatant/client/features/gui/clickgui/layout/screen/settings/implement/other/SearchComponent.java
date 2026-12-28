/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.other;

import combatant.client.util.text.SingleLineTextInput;

import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.features.gui.clickgui.ClickGuiSearch;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.features.gui.clickgui.util.ClickGuiI18n;
import combatant.client.features.gui.clickgui.util.ClickGuiMath;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.helpers.ScissorFunction;
import combatant.client.render.helpers.SystemCursor;

import combatant.client.features.gui.clickgui.layout.screen.settings.SettingsGuiPalette;
import combatant.client.features.theme.Theme;

// TODO redesign strokes (should not be accent)
// TODO: Replace custom search widget input and drawing with UiSearchField bound to the existing search model.
public final class SearchComponent {
    private static final float CORNER_RADIUS = 6f;
    private static final float STROKE_WIDTH = 1f;
    private static final float ACTION_W = 29f;

    public void render(float x, float y, float w, float h) {
        render(x, y, w, h, CLICK_GUI_MODEL);
    }

    public void render(float x, float y, float w, float h, Model model) {
        Model state = model != null ? model : CLICK_GUI_MODEL;
        boolean typing = state.focused();
        String text = state.text() == null ? "" : state.text();
        boolean hasText = !text.isEmpty();

        try (var themeScope = Theme.at(x + w * 0.5f, y + h * 0.5f)) {
            SettingsGuiPalette palette = SettingsGuiPalette.current();
            float radius = CORNER_RADIUS;
            LayoutRender2D.roundedQuad(
                    x, y, w, h, radius,
                    palette.panelBgLeft(),
                    palette.panelBgRight(),
                    palette.panelBgRight(),
                    palette.panelBgLeft()
            );
            LayoutRender2D.roundedStroke(x, y, w, h, radius, STROKE_WIDTH,
                    typing ? palette.glassEdgeStrong() : palette.panelStroke());

            float dividerX = x + w - ACTION_W;
            LayoutRender2D.rect(dividerX, y + 8f, 1f, h - 16f, palette.panelDivider());

            float tx = x + 8f;
            float ts = 24f;
            TextRenderer font = BuiltinFontCatalog.ONEST_REGULAR.renderer();
            String display = !hasText && !typing
                    ? LayoutRender2D.fitText(font, state.placeholder(), ts, Math.max(1f, w - 41f))
                    : text;
            float th = LayoutRender2D.textHeight(font, ts);
            float ty = y + (h - th) * 0.5f - 1f;
            boolean clipped = ScissorFunction.pushRaw(x + 2f, y, w - 32f, h);
            SingleLineTextInput editor = state.editor();
            if (editor != null && (hasText || typing)) {
                editor.render(tx, ty, w - 34f, h, font, ts,
                        palette.panelText(), LayoutRender2D.alpha(Theme.theme().accent() | 0xFF000000, 0.5f), typing);
            } else {
                LayoutRender2D.drawText(font, display, tx, ty, ts,
                        typing ? palette.panelText() : palette.panelMuted(), false);
            }
            if (clipped) ScissorFunction.pop();

            if (hasText) {
                float mx = combatant.client.features.gui.clickgui.ClickGuiRenderer.getMouseX();
                float my = combatant.client.features.gui.clickgui.ClickGuiRenderer.getMouseY();
                boolean clearHover = ClickGuiMath.insideRect(mx, my, dividerX, y, ACTION_W, h);
                if (clearHover) SystemCursor.set(SystemCursor.CursorType.HAND);
                float iconSize = 14f;
                float iconX = dividerX + (ACTION_W - iconSize) * 0.5f;
                float iconY = y + (h - iconSize) * 0.5f;
                CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(
                        "x", iconX, iconY, iconSize, iconSize,
                        SvgRenderOptions.overrideColor(clearHover ? palette.panelText() : palette.panelMuted())));
            } else {
                TextRenderer icons = BuiltinFontCatalog.ICONS.renderer(BuiltinFontCatalog.ONEST_REGULAR.renderer());
                float iconSize = 16f;
                String icon = "s";
                float iconW = LayoutRender2D.textWidth(icons, icon, iconSize);
                float iconH = LayoutRender2D.textHeight(icons, iconSize);
                float iconX = dividerX + (ACTION_W - iconW) * 0.5f;
                float iconY = y + (h - iconH) * 0.5f - 0.7f;
                int iconColor = typing ? palette.panelText() : palette.panelMuted();
                LayoutRender2D.drawText(icons, icon, iconX, iconY, iconSize, iconColor, false);
            }
        }
    }

    public boolean click(float x, float y, float w, float h, float mx, float my, int button) {
        return click(x, y, w, h, mx, my, button, CLICK_GUI_MODEL);
    }

    public boolean click(float x, float y, float w, float h,
                         float mx, float my, int button, Model model) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return false;
        Model state = model != null ? model : CLICK_GUI_MODEL;
        boolean inside = ClickGuiMath.insideRect(mx, my, x, y, w, h);
        if (inside) {
            String text = state.text();
            float dividerX = x + w - ACTION_W;
            if (text != null && !text.isEmpty() && ClickGuiMath.insideRect(mx, my, dividerX, y, ACTION_W, h)) {
                state.clear();
                state.setFocused(true);
                return true;
            }
            state.setFocused(true);
            if (state.editor() != null) {
                state.editor().layout(x + 8f, w - 34f, BuiltinFontCatalog.ONEST_REGULAR.renderer(), 24f);
                state.editor().beginDrag(mx,
                combatant.client.input.CombatantInput.state().isPressed(
                        combatant.client.input.InputDevice.KEYBOARD, combatant.client.input.InputKeys.LEFT_SHIFT)
                                || combatant.client.input.CombatantInput.state().isPressed(
                        combatant.client.input.InputDevice.KEYBOARD, combatant.client.input.InputKeys.RIGHT_SHIFT));
            }
            return true;
        }
        if (state.editor() != null) state.editor().unfocus();
        state.setFocused(false);
        return false;
    }

    public interface Model {
        boolean focused();
        String text();
        default String placeholder() { return ClickGuiI18n.tr("clickgui.modules.search_placeholder", "Search..."); }
        void setFocused(boolean focused);
        default void clear() {
            if (editor() != null) editor().clear();
        }
        default SingleLineTextInput editor() { return null; }
    }

    private static final Model CLICK_GUI_MODEL = new Model() {
        @Override public boolean focused() { return ClickGuiSearch.isActive(); }
        @Override public String text() { return ClickGuiSearch.getText(); }
        @Override public SingleLineTextInput editor() { return ClickGuiSearch.editor(); }
        @Override public void clear() { ClickGuiSearch.clearQuery(); }
        @Override public void setFocused(boolean focused) {
            if (focused) ClickGuiSearch.focus();
            else ClickGuiSearch.unfocus();
        }
    };
}
